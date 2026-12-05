package com.examiq.admin;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

/** Stores uploaded PDFs on disk under a random name. */
@Component
public class FileStore {
    @Value("${examiq.upload.dir:uploads}")
    private String dir;

    public String savePdf(MultipartFile file) {
        try {
            byte[] data = file.getBytes();
            if (data.length < 5 || !new String(data, 0, 5).equals("%PDF-")) throw Db.bad("Only PDF files are allowed");
            String name = UUID.randomUUID() + ".pdf";
            Files.createDirectories(Path.of(dir));
            Files.write(Path.of(dir, name), data);
            return name;
        } catch (IOException e) {
            throw new IllegalStateException("Could not store file", e);
        }
    }

    public ResponseEntity<Resource> serve(String name) {
        if (name == null || !Files.exists(Path.of(dir, name))) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "File not found");
        }
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + name + "\"")
                .body(new FileSystemResource(Path.of(dir, name)));
    }

    public void remove(String name) {
        if (name == null) return;
        try {
            Files.deleteIfExists(Path.of(dir, name));
        } catch (IOException ignored) {
            // an orphaned file is harmless
        }
    }
}
