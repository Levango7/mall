package com.example.ecommerce.dto;

import java.util.ArrayList;
import java.util.List;

/** 规格项及其可选值 */
public class SpecView {
    private Long id;
    private String name;
    private List<SpecValueView> values = new ArrayList<>();

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public List<SpecValueView> getValues() { return values; }
    public void setValues(List<SpecValueView> values) { this.values = values; }
}
