package com.examiq.notes;

import jakarta.persistence.*;
import java.time.LocalDateTime;

/** Generated flashcard deck associated 1-to-1 with an uploaded NoteDocument. */
@Entity
@Table(name = "flashcard_decks", indexes = {
        @Index(name = "idx_deck_user", columnList = "userId"),
        @Index(name = "idx_deck_doc", columnList = "documentId")
})
public class FlashcardDeck {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(nullable = false)
    public Long documentId;

    @Column(nullable = false)
    public Long userId;

    @Column(nullable = false, length = 300)
    public String title;

    @Column(length = 120)
    public String subject;

    @Column(length = 120)
    public String exam;

    public int cardCount = 0;

    public int currentIndex = 0;

    public int cardsReviewedCount = 0;

    public int gotItCount = 0;

    public int reviseAgainCount = 0;

    @Column(nullable = false, updatable = false)
    public LocalDateTime createdAt = LocalDateTime.now();

    public LocalDateTime lastRevisionAt;
}
