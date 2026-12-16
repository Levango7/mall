package com.example.ecommerce.mapper;

import com.example.ecommerce.entity.CouponScope;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.Collection;
import java.util.List;

@Mapper
public interface CouponScopeMapper {
    List<CouponScope> findByTemplateId(Long templateId);
    List<CouponScope> findByTemplateIds(@Param("templateIds") Collection<Long> templateIds);

    int insert(CouponScope scope);
}
