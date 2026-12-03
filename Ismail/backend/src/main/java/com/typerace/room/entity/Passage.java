package com.typerace.room.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "passages")
public class Passage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String passageText;

    @Column(nullable = false, length = 20)
    private String difficulty;

    @Column(nullable = false, length = 50)
    private String category;

    public Passage() {
    }

    public Passage(String passageText, String difficulty, String category) {
        this.passageText = passageText;
        this.difficulty = difficulty;
        this.category = category;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getPassageText() {
        return passageText;
    }

    public void setPassageText(String passageText) {
        this.passageText = passageText;
    }

    public String getDifficulty() {
        return difficulty;
    }

    public void setDifficulty(String difficulty) {
        this.difficulty = difficulty;
    }

    public String getCategory() {
        return category;
    }

    public void setCategory(String category) {
        this.category = category;
    }
}
