package com.examiq.notes;

import com.examiq.admin.ApiErrors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Secure permanent disk storage for multi-format uploaded notes (PDF, DOC, DOCX, PPT, PPTX).
 * Validates real file signatures (magic bytes / internal structure), prevents path traversal,
 * and stores files with UUID keys while keeping sanitized original filenames in DB.
 */
@Component
public class NotesStorageService {

    public static final long MAX_FILE_SIZE_BYTES = 25L * 1024L * 1024L;
    private static final Set<String> ALLOWED_FORMATS = Set.of("pdf", "doc", "docx", "ppt", "pptx");

    private static final Map<String, String> MIME_BY_EXT = Map.of(
            "pdf", "application/pdf",
            "doc", "application/msword",
            "docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "ppt", "application/vnd.ms-powerpoint",
            "pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation"
    );

    @Value("${examiq.upload.dir:uploads}")
    private String uploadBaseDir;

    public record ValidatedUpload(
            String sanitizedOriginalName,
            String format,
            String mimeType,
            String storageRelativePath,
            Path absolutePath,
            long fileSize
    ) {}

    public String sanitizeFilename(String rawName) {
        String name = rawName == null ? "notes" : rawName.replace('\\', '/');
        int slash = name.lastIndexOf('/');
        if (slash >= 0) name = name.substring(slash + 1);
        name = name.replaceAll("[\\r\\n\\t\\u0000\"<>|*?:]", "_").trim();
        if (name.isBlank() || ".".equals(name) || "..".equals(name)) {
            return "study-notes";
        }
        return name.length() > 240 ? name.substring(name.length() - 240) : name;
    }

    public ValidatedUpload validateAndStore(MultipartFile file) {
        if (file == null) {
            throw new ApiErrors.CodedException(HttpStatus.BAD_REQUEST, "MISSING_FILE", "Please select a file to upload.");
        }

        String originalName = sanitizeFilename(file.getOriginalFilename());
        int dot = originalName.lastIndexOf('.');
        String ext = (dot >= 0 && dot < originalName.length() - 1)
                ? originalName.substring(dot + 1).toLowerCase(Locale.ROOT)
                : "";

        if (!ALLOWED_FORMATS.contains(ext)) {
            throw new ApiErrors.CodedException(
                    HttpStatus.BAD_REQUEST,
                    "UNSUPPORTED_FILE_TYPE",
                    "Unsupported file format. Please upload PDF, DOC, DOCX, PPT, or PPTX files."
            );
        }

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new ApiErrors.CodedException(HttpStatus.BAD_REQUEST, "CORRUPTED_FILE", "Unable to read uploaded file.");
        }

        if (bytes.length == 0) {
            throw new ApiErrors.CodedException(
                    HttpStatus.BAD_REQUEST,
                    "EMPTY_FILE",
                    "This file is empty or contains no readable notes. Please upload a file containing study material."
            );
        }

        if (bytes.length > MAX_FILE_SIZE_BYTES) {
            throw new ApiErrors.CodedException(
                    HttpStatus.BAD_REQUEST,
                    "FILE_TOO_LARGE",
                    "This file is larger than 25 MB. Please choose a smaller file."
            );
        }

        validateMagicBytes(ext, bytes);

        try {
            Path notesRoot = notesRootPath();
            Files.createDirectories(notesRoot);
            String storedFileName = UUID.randomUUID() + "." + ext;
            Path target = resolveSafe(storedFileName);
            Files.write(target, bytes);
            return new ValidatedUpload(
                    originalName,
                    ext,
                    MIME_BY_EXT.getOrDefault(ext, "application/octet-stream"),
                    storedFileName,
                    target,
                    bytes.length
            );
        } catch (IOException e) {
            throw new IllegalStateException("Failed to persist uploaded notes file", e);
        }
    }

    private void validateMagicBytes(String ext, byte[] bytes) {
        if ("pdf".equals(ext)) {
            if (bytes.length < 5 || !new String(bytes, 0, 5, StandardCharsets.US_ASCII).equals("%PDF-")) {
                throw new ApiErrors.CodedException(
                        HttpStatus.BAD_REQUEST,
                        "CORRUPTED_FILE",
                        "File extension is .pdf, but the file header is not a valid PDF document."
                );
            }
            return;
        }

        boolean isZip = bytes.length >= 4
                && bytes[0] == 'P' && bytes[1] == 'K' && bytes[2] == 0x03 && bytes[3] == 0x04;

        if ("docx".equals(ext) || "pptx".equals(ext)) {
            if (!isZip) {
                throw new ApiErrors.CodedException(
                        HttpStatus.BAD_REQUEST,
                        "CORRUPTED_FILE",
                        "File extension is ." + ext + ", but it does not have a valid Office Open XML container."
                );
            }
            String requiredEntry = "docx".equals(ext) ? "word/document.xml" : "ppt/presentation.xml";
            if (!zipContainsEntry(bytes, requiredEntry)) {
                throw new ApiErrors.CodedException(
                        HttpStatus.BAD_REQUEST,
                        "CORRUPTED_FILE",
                        "This ." + ext + " archive is missing required document content (" + requiredEntry + ")."
                );
            }
            return;
        }

        boolean isOle2 = bytes.length >= 8
                && (bytes[0] & 0xFF) == 0xD0 && (bytes[1] & 0xFF) == 0xCF
                && (bytes[2] & 0xFF) == 0x11 && (bytes[3] & 0xFF) == 0xE0
                && (bytes[4] & 0xFF) == 0xA1 && (bytes[5] & 0xFF) == 0xB1
                && (bytes[6] & 0xFF) == 0x1A && (bytes[7] & 0xFF) == 0xE1;

        boolean isRtf = new String(bytes, 0, Math.min(bytes.length, 16), StandardCharsets.US_ASCII)
                .trim().startsWith("{\\rtf");

        if ("doc".equals(ext)) {
            if (isZip) {
                throw new ApiErrors.CodedException(HttpStatus.BAD_REQUEST, "CORRUPTED_FILE",
                        "This looks like a .docx file renamed as .doc. Please rename it to .docx and try again.");
            }
            if (!isOle2 && !isRtf) {
                throw new ApiErrors.CodedException(HttpStatus.BAD_REQUEST, "CORRUPTED_FILE",
                        "File extension is .doc, but content is not a valid Word document.");
            }
            return;
        }

        if ("ppt".equals(ext)) {
            if (isZip) {
                throw new ApiErrors.CodedException(HttpStatus.BAD_REQUEST, "CORRUPTED_FILE",
                        "This looks like a .pptx file renamed as .ppt. Please rename it to .pptx and try again.");
            }
            if (!isOle2) {
                throw new ApiErrors.CodedException(HttpStatus.BAD_REQUEST, "CORRUPTED_FILE",
                        "File extension is .ppt, but content is not a valid PowerPoint presentation.");
            }
        }
    }

    private boolean zipContainsEntry(byte[] bytes, String requiredEntry) {
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (requiredEntry.equalsIgnoreCase(entry.getName())) {
                    return true;
                }
            }
            return false;
        } catch (Exception e) {
            return false;
        }
    }

    public Path notesRootPath() {
        return Path.of(uploadBaseDir, "notes").toAbsolutePath().normalize();
    }

    public Path resolveSafe(String relativeName) {
        Path root = notesRootPath();
        Path resolved = root.resolve(relativeName).normalize();
        if (!resolved.startsWith(root)) {
            throw new SecurityException("Invalid storage path");
        }
        return resolved;
    }

    public ResponseEntity<Resource> serve(NoteDocument doc) {
        Path p = resolveSafe(doc.storagePath);
        if (!Files.exists(p)) {
            throw new ApiErrors.CodedException(HttpStatus.NOT_FOUND, "FILE_NOT_FOUND", "Stored notes file not found on disk.");
        }
        MediaType mt;
        try {
            mt = MediaType.parseMediaType(doc.mimeType != null ? doc.mimeType : "application/octet-stream");
        } catch (Exception e) {
            mt = MediaType.APPLICATION_OCTET_STREAM;
        }
        String safeDownloadName = sanitizeFilename(doc.originalFilename);
        return ResponseEntity.ok()
                .contentType(mt)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + safeDownloadName + "\"")
                .body(new FileSystemResource(p));
    }

    public void delete(String relativeName) {
        if (relativeName == null || relativeName.isBlank()) return;
        try {
            Files.deleteIfExists(resolveSafe(relativeName));
        } catch (Exception ignored) {
        }
    }
}
