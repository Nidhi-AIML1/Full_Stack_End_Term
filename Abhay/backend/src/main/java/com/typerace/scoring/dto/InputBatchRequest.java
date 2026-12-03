package com.typerace.scoring.dto;

public class InputBatchRequest {

    private Long racerId;
    private int sequenceNumber;
    private String text = "";
    private int backspaceCount = 0;

    public Long getRacerId() {
        return racerId;
    }

    public void setRacerId(Long racerId) {
        this.racerId = racerId;
    }

    public int getSequenceNumber() {
        return sequenceNumber;
    }

    public void setSequenceNumber(int sequenceNumber) {
        this.sequenceNumber = sequenceNumber;
    }

    public String getText() {
        return text;
    }

    public void setText(String text) {
        this.text = text;
    }

    public int getBackspaceCount() {
        return backspaceCount;
    }

    public void setBackspaceCount(int backspaceCount) {
        this.backspaceCount = backspaceCount;
    }
}
