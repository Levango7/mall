package com.example.ecommerce.cache;

import com.example.ecommerce.config.RedisAppProperties;
import com.example.ecommerce.entity.Category;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;

import java.util.List;
import java.util.function.Supplier;

/** 启用中分类列表缓存：首页筛选与商品表单高频读取，分类维护后失效。 */
@Component
public class CategoryCache {
    private static final String ACTIVE_KEY = "category:active";
    private static final TypeReference<List<Category>> CATEGORY_LIST_TYPE = new TypeReference<>() { };

    private final RedisCacheTemplate cacheTemplate;
    private final RedisAppProperties properties;

    public CategoryCache(RedisCacheTemplate cacheTemplate, RedisAppProperties properties) {
        this.cacheTemplate = cacheTemplate;
        this.properties = properties;
    }

    public List<Category> getActiveList(Supplier<List<Category>> loader) {
        return cacheTemplate.getOrLoad(ACTIVE_KEY, CATEGORY_LIST_TYPE,
                properties.getCategoryActiveTtlSeconds(), loader, null);
    }

    public void evictActiveList() {
        cacheTemplate.evict(ACTIVE_KEY);
    }
}
