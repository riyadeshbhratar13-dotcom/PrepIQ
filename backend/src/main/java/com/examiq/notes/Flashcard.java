package com.examiq.notes;

import jakarta.persistence.*;
import java.time.LocalDateTime;

/** Individual study flashcard belonging to a FlashcardDeck. */
@Entity
@Table(name = "flashcards", indexes = {
        @Index(name = "idx_card_deck", columnList = "deckId")
})
public class Flashcard {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(nullable = false)
    public Long deckId;

    public int cardOrder = 0;

    @Column(nullable = false, length = 2000)
    public String question;

    @Column(nullable = false, length = 4000)
    public String answer;

    @Column(length = 1000)
    public String hint;

    @Column(length = 150)
    public String topic;

    @Column(length = 150)
    public String chapter;

    @Column(length = 24)
    public String difficulty = "MEDIUM";

    @Column(length = 32)
    public String cardType = "CONCEPT";

    public Integer sourceChunkIndex;

    @Column(length = 600)
    public String sourceExcerpt;

    @Column(nullable = false, length = 24)
    public String revisionStatus = "NEW"; // NEW, GOT_IT, REVISE_AGAIN

    public LocalDateTime lastReviewedAt;
}
