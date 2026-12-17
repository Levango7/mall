package com.example.ecommerce.service.impl;

import com.example.ecommerce.cache.ProductCatalogCache;
import com.example.ecommerce.cache.RedisBloomFilter;
import com.example.ecommerce.common.BusinessException;
import com.example.ecommerce.dto.PageView;
import com.example.ecommerce.entity.Product;
import com.example.ecommerce.mapper.CategoryMapper;
import com.example.ecommerce.mapper.ProductMapper;
import com.example.ecommerce.mapper.ProductSkuMapper;
import com.example.ecommerce.service.ProductService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

@Service
public class ProductServiceImpl implements ProductService {
    private static final int MAX_PAGE_SIZE = 100;

    private final ProductMapper productMapper;
    private final ProductSkuMapper productSkuMapper;
    private final CategoryMapper categoryMapper;
    private final ProductCatalogCache productCatalogCache;
    private final RedisBloomFilter bloomFilter;

    public ProductServiceImpl(ProductMapper productMapper, ProductSkuMapper productSkuMapper,
                              CategoryMapper categoryMapper, ProductCatalogCache productCatalogCache,
                              RedisBloomFilter bloomFilter) {
        this.productMapper = productMapper;
        this.productSkuMapper = productSkuMapper;
        this.categoryMapper = categoryMapper;
        this.productCatalogCache = productCatalogCache;
        this.bloomFilter = bloomFilter;
    }

    @Override
    public Product findById(Long id) {
        return productCatalogCache.findProduct(id, () -> productMapper.findById(id));
    }

    @Override
    public List<Product> findAll() {
        return productMapper.findAll();
    }

    @Override
    public PageView<Product> findPage(String keyword, Integer categoryId, Integer status,
                                      int page, int size) {
        return findPage(keyword, categoryId, status, page, size, null, null, null);
    }

    @Override
    public PageView<Product> findPage(String keyword, Integer categoryId, Integer status,
                                      int page, int size, BigDecimal minPrice, BigDecimal maxPrice,
                                      String sort) {
        if (page < 1) {
            throw BusinessException.badRequest("页码必须大于 0");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw BusinessException.badRequest("每页数量应在 1-100 之间");
        }
        if (status != null && status != 0 && status != 1) {
            throw BusinessException.badRequest("商品状态不正确");
        }
        if (minPrice != null && minPrice.compareTo(BigDecimal.ZERO) < 0) {
            throw BusinessException.badRequest("最低价不能为负数");
        }
        if (maxPrice != null && maxPrice.compareTo(BigDecimal.ZERO) < 0) {
            throw BusinessException.badRequest("最高价不能为负数");
        }
        if (minPrice != null && maxPrice != null && minPrice.compareTo(maxPrice) > 0) {
            throw BusinessException.badRequest("最低价不能高于最高价");
        }
        String normalizedKeyword = keyword == null ? null : keyword.trim();
        if (normalizedKeyword != null && normalizedKeyword.isEmpty()) {
            normalizedKeyword = null;
        }
        String normalizedSort = normalizeSort(sort);
        long total = productMapper.countPage(normalizedKeyword, categoryId, status, minPrice, maxPrice);
        List<Product> items = productMapper.findPage(normalizedKeyword, categoryId, status,
                minPrice, maxPrice, normalizedSort, (page - 1) * size, size);
        return new PageView<>(items, page, size, total);
    }

    private String normalizeSort(String sort) {
        if (sort == null || sort.trim().isEmpty()) {
            return "default";
        }
        String value = sort.trim().toLowerCase();
        if ("default".equals(value) || "newest".equals(value)
                || "price_asc".equals(value) || "price_desc".equals(value)) {
            return value;
        }
        throw BusinessException.badRequest("排序方式不正确");
    }

    @Override
    @Transactional
    public Product add(Product product) {
        if (product == null) {
            throw BusinessException.badRequest("商品信息不能为空");
        }
        String name = normalizeName(product.getName());
        BigDecimal price = requirePrice(product.getPrice());
        Integer stock = requireStock(product.getStock());
        Integer categoryId = requireCategory(product.getCategoryId());
        String description = normalizeDescription(product.getDescription());
        String image = normalizeImage(product.getImage());
        int status = normalizeStatus(product.getStatus(), 1);

        product.setName(name);
        product.setDescription(description);
        product.setPrice(price);
        product.setStock(stock);
        product.setCategoryId(categoryId);
        product.setImage(image);
        product.setStatus(status);
        // 新建商品默认单规格；多规格必须通过 SKU 配置接口启用
        product.setHasSku(false);
        productMapper.insert(product);
        bloomFilter.addProductId(product.getId());
        productCatalogCache.evictProduct(product.getId());
        return productMapper.findById(product.getId());
    }

    @Override
    @Transactional
    public void update(Product product) {
        if (product == null || product.getId() == null) {
            throw BusinessException.badRequest("商品 ID 不能为空");
        }
        Product existing = productMapper.findById(product.getId());
        if (existing == null) {
            throw BusinessException.notFound("商品不存在");
        }

        existing.setName(normalizeName(product.getName() == null ? existing.getName() : product.getName()));
        existing.setDescription(normalizeDescription(
                product.getDescription() == null ? existing.getDescription() : product.getDescription()));
        if (product.getCategoryId() != null) {
            existing.setCategoryId(requireCategory(product.getCategoryId()));
        }
        if (product.getStatus() != null) {
            existing.setStatus(normalizeStatus(product.getStatus(), existing.getStatus()));
        }
        if (product.getImage() != null) {
            existing.setImage(normalizeImage(product.getImage()));
        }
        // 多规格商品的价格与库存以 SKU 为准，不允许通过商品表单覆盖
        if (!Boolean.TRUE.equals(existing.getHasSku())) {
            if (product.getPrice() != null) {
                existing.setPrice(requirePrice(product.getPrice()));
            }
            if (product.getStock() != null) {
                existing.setStock(requireStock(product.getStock()));
            }
        }
        productMapper.update(existing);
        productCatalogCache.evictProduct(existing.getId());
    }

    @Override
    @Transactional
    public void delete(Long id) {
        Product existing = productMapper.findById(id);
        if (existing == null) {
            throw BusinessException.notFound("商品不存在");
        }
        if (productSkuMapper.countByProductId(id) > 0) {
            productMapper.updateStatus(id, 0);
            productCatalogCache.evictProduct(id);
            return;
        }
        productMapper.delete(id);
        productCatalogCache.evictProduct(id);
    }

    private String normalizeName(String name) {
        String value = name == null ? "" : name.trim();
        if (value.isEmpty()) {
            throw BusinessException.badRequest("商品名称不能为空");
        }
        if (value.length() > 100) {
            throw BusinessException.badRequest("商品名称不能超过 100 个字符");
        }
        return value;
    }

    private String normalizeDescription(String description) {
        String value = description == null ? "" : description.trim();
        if (value.length() > 500) {
            throw BusinessException.badRequest("商品描述不能超过 500 个字符");
        }
        return value;
    }

    private String normalizeImage(String image) {
        if (image == null) {
            return null;
        }
        String value = image.trim();
        if (value.length() > 500) {
            throw BusinessException.badRequest("商品图片地址不能超过 500 个字符");
        }
        return value.isEmpty() ? null : value;
    }

    private BigDecimal requirePrice(BigDecimal price) {
        if (price == null) {
            throw BusinessException.badRequest("商品价格不能为空");
        }
        if (price.compareTo(BigDecimal.ZERO) < 0) {
            throw BusinessException.badRequest("商品价格不能为负数");
        }
        return price;
    }

    private Integer requireStock(Integer stock) {
        if (stock == null) {
            throw BusinessException.badRequest("商品库存不能为空");
        }
        if (stock < 0) {
            throw BusinessException.badRequest("商品库存不能为负数");
        }
        return stock;
    }

    private Integer requireCategory(Integer categoryId) {
        if (categoryId == null) {
            throw BusinessException.badRequest("请选择商品分类");
        }
        if (categoryMapper.findById(categoryId.longValue()) == null) {
            throw BusinessException.badRequest("商品分类不存在");
        }
        return categoryId;
    }

    private int normalizeStatus(Integer status, Integer defaultStatus) {
        if (status == null) {
            return defaultStatus == null ? 1 : defaultStatus;
        }
        if (status != 0 && status != 1) {
            throw BusinessException.badRequest("商品状态不正确");
        }
        return status;
    }
}
