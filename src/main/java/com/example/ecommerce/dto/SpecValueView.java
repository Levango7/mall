package com.example.ecommerce.dto;

/** 规格值展示项 */
public class SpecValueView {
    private Long id;
    private String value;
    private String image;

    public SpecValueView() {
    }

    public SpecValueView(Long id, String value, String image) {
        this.id = id;
        this.value = value;
        this.image = image;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getValue() { return value; }
    public void setValue(String value) { this.value = value; }
    public String getImage() { return image; }
    public void setImage(String image) { this.image = image; }
}
