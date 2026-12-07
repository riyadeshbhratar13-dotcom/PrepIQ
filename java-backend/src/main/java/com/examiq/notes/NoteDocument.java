package com.examiq.notes;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import java.time.LocalDateTime;

/** Permanent metadata for each study document uploaded under Notes & Flashcards. */
@Entity
@Table(name = "note_documents", indexes = {
        @Index(name = "idx_note_doc_user", columnList = "userId")
})
public class NoteDocument {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(nullable = false)
    public Long userId;

    @Column(nullable = false, length = 300)
    public String originalFilename;

    @Column(nullable = false, length = 16)
    public String fileFormat;

    @Column(length = 160)
    public String mimeType;

    @Column(nullable = false, length = 400)
    public String storagePath;

    public long fileSize;

    @Column(length = 120)
    public String subject;

    @Column(length = 120)
    public String exam;

    @Column(nullable = false, length = 24)
    public String processingStatus = "PENDING"; // PENDING, PROCESSING, COMPLETED, FAILED

    public int progressPercent = 0;

    @Column(length = 600)
    public String statusMessage;

    @Column(length = 64)
    public String errorCode;

    public int pageCount = 0;

    public boolean ocrUsed = false;

    @Column(length = 64)
    public String aiProvider;

    public int wordCount = 0;

    @JdbcTypeCode(SqlTypes.LONG32VARCHAR)
    public String extractedPreview;

    @Column(nullable = false, updatable = false)
    public LocalDateTime createdAt = LocalDateTime.now();

    public LocalDateTime completedAt;
}
