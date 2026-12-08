package com.example.ecommerce.entity;

import java.io.Serializable;
import java.util.Date;

/** 商品规格值，例如“黑色”“256GB” */
public class ProductSpecValue implements Serializable {
    private Long id;
    private Long specId;
    private String value;
    private String image;
    private Integer sortNo;
    private Date createTime;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getSpecId() { return specId; }
    public void setSpecId(Long specId) { this.specId = specId; }
    public String getValue() { return value; }
    public void setValue(String value) { this.value = value; }
    public String getImage() { return image; }
    public void setImage(String image) { this.image = image; }
    public Integer getSortNo() { return sortNo; }
    public void setSortNo(Integer sortNo) { this.sortNo = sortNo; }
    public Date getCreateTime() { return createTime; }
    public void setCreateTime(Date createTime) { this.createTime = createTime; }
}
