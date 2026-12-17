package com.example.ecommerce.cache;

import com.example.ecommerce.config.RedisAppProperties;
import com.example.ecommerce.dto.ProductSkuView;
import com.example.ecommerce.entity.Product;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;

import java.util.function.Supplier;

/**
 * 商品详情与 SKU 视图缓存：读加速 + 布隆防穿透 + 互斥重建 + 抖动 TTL + 故障降级。
 * 所有写路径（商品/SKU 维护、下单扣库存、取消/超时/退款回补）统一调用 evictProduct 失效。
 */
@Component
public class ProductCatalogCache {
    private static final TypeReference<Product> PRODUCT_TYPE = new TypeReference<>() { };
    private static final TypeReference<ProductSkuView> SKU_VIEW_TYPE = new TypeReference<>() { };

    private final RedisCacheTemplate cacheTemplate;
    private final RedisBloomFilter bloomFilter;
    private final RedisAppProperties properties;

    public ProductCatalogCache(RedisCacheTemplate cacheTemplate, RedisBloomFilter bloomFilter,
                               RedisAppProperties properties) {
        this.cacheTemplate = cacheTemplate;
        this.bloomFilter = bloomFilter;
        this.properties = properties;
    }

    public Product findProduct(Long productId, Supplier<Product> loader) {
        if (productId == null) {
            return null;
        }
        return cacheTemplate.getOrLoad(detailKey(productId), PRODUCT_TYPE,
                properties.getProductDetailTtlSeconds(), loader,
                () -> bloomFilter.isDefinitelyAbsent(productId));
    }

    public ProductSkuView findProductSkus(Long productId, Supplier<ProductSkuView> loader) {
        if (productId == null) {
            return null;
        }
        return cacheTemplate.getOrLoad(skuKey(productId), SKU_VIEW_TYPE,
                properties.getProductSkuTtlSeconds(), loader,
                () -> bloomFilter.isDefinitelyAbsent(productId));
    }

    public void evictProduct(Long productId) {
        if (productId == null) {
            return;
        }
        cacheTemplate.evict(detailKey(productId), skuKey(productId));
    }

    private String detailKey(Long productId) {
        return "product:detail:" + productId;
    }

    private String skuKey(Long productId) {
        return "product:skus:" + productId;
    }
}
