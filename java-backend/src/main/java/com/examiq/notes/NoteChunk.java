package com.examiq.notes;

import jakarta.persistence.*;

/** Persisted semantic text chunk of an uploaded NoteDocument used for RAG retrieval. */
@Entity
@Table(name = "note_chunks", indexes = {
        @Index(name = "idx_chunk_doc", columnList = "documentId"),
        @Index(name = "idx_chunk_user", columnList = "userId")
})
public class NoteChunk {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(nullable = false)
    public Long documentId;

    @Column(nullable = false)
    public Long userId;

    public int chunkIndex = 0;

    @Column(length = 120)
    public String sectionLabel;

    @Column(length = 220)
    public String heading;

    @Column(nullable = false, columnDefinition = "TEXT")
    public String content;
}
