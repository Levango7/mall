package com.example.ecommerce.service.impl;

import com.example.ecommerce.cache.ProductCatalogCache;
import com.example.ecommerce.common.BusinessException;
import com.example.ecommerce.dto.ProductSkuView;
import com.example.ecommerce.dto.SkuConfigRequest;
import com.example.ecommerce.dto.SkuUpdateRequest;
import com.example.ecommerce.dto.SkuView;
import com.example.ecommerce.dto.SpecValueView;
import com.example.ecommerce.dto.SpecView;
import com.example.ecommerce.entity.Product;
import com.example.ecommerce.entity.ProductSku;
import com.example.ecommerce.entity.ProductSkuSpec;
import com.example.ecommerce.entity.ProductSpec;
import com.example.ecommerce.entity.ProductSpecValue;
import com.example.ecommerce.mapper.ProductMapper;
import com.example.ecommerce.mapper.ProductSkuMapper;
import com.example.ecommerce.service.ProductSkuService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class ProductSkuServiceImpl implements ProductSkuService {
    private static final int MAX_SPECS = 3;
    private static final int MAX_SKUS = 200;

    private final ProductMapper productMapper;
    private final ProductSkuMapper productSkuMapper;
    private final ProductCatalogCache productCatalogCache;

    public ProductSkuServiceImpl(ProductMapper productMapper, ProductSkuMapper productSkuMapper,
                                 ProductCatalogCache productCatalogCache) {
        this.productMapper = productMapper;
        this.productSkuMapper = productSkuMapper;
        this.productCatalogCache = productCatalogCache;
    }

    @Override
    public ProductSkuView getProductSkus(Long productId) {
        if (productId == null) {
            throw BusinessException.badRequest("商品 ID 不能为空");
        }
        // 先读商品详情缓存（未命中时由布隆过滤器拦截不存在 ID），再读 SKU 视图缓存
        Product product = productCatalogCache.findProduct(productId, () -> productMapper.findById(productId));
        if (product == null) {
            throw BusinessException.notFound("商品不存在");
        }
        return productCatalogCache.findProductSkus(productId, () -> buildProductSkuView(productId, product));
    }

    private ProductSkuView buildProductSkuView(Long productId, Product product) {
        ProductSkuView view = new ProductSkuView();
        view.setProductId(productId);
        boolean hasSku = Boolean.TRUE.equals(product.getHasSku());
        view.setHasSku(hasSku);
        if (!hasSku) {
            return view;
        }

        Map<Long, SpecView> specViews = new LinkedHashMap<>();
        for (ProductSpec spec : productSkuMapper.findSpecsByProductId(productId)) {
            SpecView specView = new SpecView();
            specView.setId(spec.getId());
            specView.setName(spec.getName());
            specViews.put(spec.getId(), specView);
        }
        for (ProductSpecValue value : productSkuMapper.findSpecValuesByProductId(productId)) {
            SpecView specView = specViews.get(value.getSpecId());
            if (specView != null) {
                specView.getValues().add(new SpecValueView(value.getId(), value.getValue(), value.getImage()));
            }
        }
        view.setSpecs(new ArrayList<>(specViews.values()));

        Map<Long, List<Long>> specValueIdsBySku = new LinkedHashMap<>();
        for (ProductSkuSpec relation : productSkuMapper.findSkuSpecsByProductId(productId)) {
            specValueIdsBySku.computeIfAbsent(relation.getSkuId(), key -> new ArrayList<>())
                    .add(relation.getSpecValueId());
        }
        List<SkuView> skuViews = new ArrayList<>();
        for (ProductSku sku : productSkuMapper.findByProductId(productId)) {
            SkuView skuView = new SkuView();
            skuView.setId(sku.getId());
            skuView.setSkuCode(sku.getSkuCode());
            skuView.setSpecText(sku.getSpecText());
            skuView.setPrice(sku.getPrice());
            skuView.setStock(sku.getStock());
            skuView.setImage(sku.getImage());
            skuView.setStatus(sku.getStatus());
            skuView.setSpecValueIds(specValueIdsBySku.getOrDefault(sku.getId(), new ArrayList<>()));
            skuViews.add(skuView);
        }
        view.setSkus(skuViews);
        return view;
    }

    @Override
    @Transactional
    public void configureSkus(Long productId, SkuConfigRequest request) {
        if (productId == null) {
            throw BusinessException.badRequest("商品 ID 不能为空");
        }
        Product product = productMapper.findById(productId);
        if (product == null) {
            throw BusinessException.notFound("商品不存在");
        }
        if (Boolean.TRUE.equals(product.getHasSku()) || productSkuMapper.countByProductId(productId) > 0) {
            throw BusinessException.conflict("SKU_ALREADY_CONFIGURED",
                    "商品已配置 SKU，请直接维护现有 SKU");
        }
        if (request == null || request.getSpecs() == null || request.getSpecs().isEmpty()
                || request.getSkus() == null || request.getSkus().isEmpty()) {
            throw BusinessException.badRequest("请完整填写规格与 SKU 信息");
        }
        if (request.getSpecs().size() > MAX_SPECS) {
            throw BusinessException.badRequest("最多支持 " + MAX_SPECS + " 个规格项");
        }
        if (request.getSkus().size() > MAX_SKUS) {
            throw BusinessException.badRequest("单个商品最多配置 " + MAX_SKUS + " 个 SKU");
        }

        // 规格项与规格值：保持填写顺序，并校验名称/值唯一
        Map<String, Map<String, SkuConfigRequest.ValueConfig>> specValueMap = new LinkedHashMap<>();
        int combinationCount = 1;
        for (SkuConfigRequest.SpecConfig spec : request.getSpecs()) {
            if (spec == null) {
                throw BusinessException.badRequest("规格项不能为空");
            }
            String specName = requireText(spec.getName(), "规格名称", 50);
            if (specValueMap.containsKey(specName)) {
                throw BusinessException.badRequest("规格名称重复：" + specName);
            }
            if (spec.getValues() == null || spec.getValues().isEmpty()) {
                throw BusinessException.badRequest("规格“" + specName + "”至少需要一个规格值");
            }
            Map<String, SkuConfigRequest.ValueConfig> values = new LinkedHashMap<>();
            for (SkuConfigRequest.ValueConfig value : spec.getValues()) {
                if (value == null) {
                    throw BusinessException.badRequest("规格值不能为空");
                }
                String text = requireText(value.getValue(), "规格值", 50);
                if (values.put(text, value) != null) {
                    throw BusinessException.badRequest("规格“" + specName + "”的规格值重复：" + text);
                }
            }
            specValueMap.put(specName, values);
            combinationCount *= values.size();
            if (combinationCount > MAX_SKUS) {
                throw BusinessException.badRequest("规格值组合超过 " + MAX_SKUS + " 个，请减少规格值");
            }
        }

        // SKU：必须为每个规格项选择一个值，且组合不能重复
        Set<String> skuCodes = new HashSet<>();
        Set<String> combinations = new HashSet<>();
        for (int i = 0; i < request.getSkus().size(); i++) {
            SkuConfigRequest.SkuItem item = request.getSkus().get(i);
            if (item == null) {
                throw BusinessException.badRequest("SKU 不能为空");
            }
            requirePrice(item.getPrice());
            requireStock(item.getStock());
            normalizeStatus(item.getStatus());
            if (item.getSpecValues() == null || item.getSpecValues().size() != specValueMap.size()) {
                throw BusinessException.badRequest("每个 SKU 必须为所有规格项各选择一个规格值");
            }
            Map<String, String> selections = new LinkedHashMap<>();
            for (SkuConfigRequest.SpecSelection selection : item.getSpecValues()) {
                if (selection == null) {
                    throw BusinessException.badRequest("SKU 规格值不能为空");
                }
                String specName = requireText(selection.getSpecName(), "规格名称", 50);
                String value = requireText(selection.getValue(), "规格值", 50);
                Map<String, SkuConfigRequest.ValueConfig> options = specValueMap.get(specName);
                if (options == null) {
                    throw BusinessException.badRequest("SKU 引用了不存在的规格项：" + specName);
                }
                if (!options.containsKey(value)) {
                    throw BusinessException.badRequest("规格“" + specName + "”不存在规格值：" + value);
                }
                if (selections.put(specName, value) != null) {
                    throw BusinessException.badRequest("SKU 在规格“" + specName + "”上重复选择了规格值");
                }
            }
            if (selections.size() != specValueMap.size()) {
                throw BusinessException.badRequest("每个 SKU 必须为所有规格项各选择一个规格值");
            }
            if (!combinations.add(buildCombinationKey(specValueMap.keySet(), selections))) {
                throw BusinessException.conflict("SKU_COMBINATION_DUPLICATED", "SKU 规格组合重复");
            }

            String skuCode = normalizeSkuCode(item.getSkuCode());
            if (skuCode == null) {
                skuCode = "P" + productId + "-" + (i + 1);
            }
            if (!skuCodes.add(skuCode)) {
                throw BusinessException.conflict("SKU_CODE_DUPLICATED", "SKU 编码重复：" + skuCode);
            }
            if (productSkuMapper.findBySkuCode(skuCode) != null) {
                throw BusinessException.conflict("SKU_CODE_DUPLICATED", "SKU 编码已存在：" + skuCode);
            }
        }

        // 写入规格项与规格值
        Map<String, Long> specIdByName = new LinkedHashMap<>();
        Map<String, Map<String, Long>> valueIdByName = new LinkedHashMap<>();
        int specSort = 0;
        for (Map.Entry<String, Map<String, SkuConfigRequest.ValueConfig>> specEntry : specValueMap.entrySet()) {
            ProductSpec spec = new ProductSpec();
            spec.setProductId(productId);
            spec.setName(specEntry.getKey());
            spec.setSortNo(specSort++);
            productSkuMapper.insertSpec(spec);
            specIdByName.put(specEntry.getKey(), spec.getId());

            Map<String, Long> valueIds = new LinkedHashMap<>();
            int valueSort = 0;
            for (Map.Entry<String, SkuConfigRequest.ValueConfig> valueEntry : specEntry.getValue().entrySet()) {
                ProductSpecValue value = new ProductSpecValue();
                value.setSpecId(spec.getId());
                value.setValue(valueEntry.getKey());
                value.setImage(normalizeImage(valueEntry.getValue().getImage()));
                value.setSortNo(valueSort++);
                productSkuMapper.insertSpecValue(value);
                valueIds.put(valueEntry.getKey(), value.getId());
            }
            valueIdByName.put(specEntry.getKey(), valueIds);
        }

        // 写入 SKU 与规格关联
        List<String> specNames = new ArrayList<>(specValueMap.keySet());
        for (int i = 0; i < request.getSkus().size(); i++) {
            SkuConfigRequest.SkuItem item = request.getSkus().get(i);
            Map<String, String> selections = new LinkedHashMap<>();
            for (SkuConfigRequest.SpecSelection selection : item.getSpecValues()) {
                selections.put(selection.getSpecName().trim(), selection.getValue().trim());
            }

            List<String> specTexts = new ArrayList<>();
            for (String specName : specNames) {
                specTexts.add(selections.get(specName));
            }

            ProductSku sku = new ProductSku();
            sku.setProductId(productId);
            String skuCode = normalizeSkuCode(item.getSkuCode());
            sku.setSkuCode(skuCode == null ? "P" + productId + "-" + (i + 1) : skuCode);
            sku.setSpecText(String.join(" / ", specTexts));
            sku.setPrice(item.getPrice());
            sku.setStock(item.getStock());
            sku.setImage(normalizeImage(item.getImage()));
            sku.setStatus(normalizeStatus(item.getStatus()));
            productSkuMapper.insertSku(sku);

            for (String specName : specNames) {
                ProductSkuSpec relation = new ProductSkuSpec();
                relation.setSkuId(sku.getId());
                relation.setSpecId(specIdByName.get(specName));
                relation.setSpecValueId(valueIdByName.get(specName).get(selections.get(specName)));
                productSkuMapper.insertSkuSpec(relation);
            }
        }

        recomputeAggregate(productId);
        productCatalogCache.evictProduct(productId);
    }

    @Override
    @Transactional
    public void updateSku(Long productId, Long skuId, SkuUpdateRequest request) {
        if (productId == null || skuId == null) {
            throw BusinessException.badRequest("商品 ID 与 SKU ID 不能为空");
        }
        Product product = productMapper.findById(productId);
        if (product == null) {
            throw BusinessException.notFound("商品不存在");
        }
        ProductSku sku = productSkuMapper.findById(skuId);
        if (sku == null || !productId.equals(sku.getProductId())) {
            throw BusinessException.notFound("SKU 不存在");
        }
        if (request == null) {
            throw BusinessException.badRequest("SKU 信息不能为空");
        }
        requirePrice(request.getPrice());
        requireStock(request.getStock());

        sku.setPrice(request.getPrice());
        sku.setStock(request.getStock());
        if (request.getImage() != null) {
            sku.setImage(normalizeImage(request.getImage()));
        }
        if (request.getStatus() != null) {
            sku.setStatus(normalizeStatus(request.getStatus()));
        }
        if (productSkuMapper.updateSku(sku) == 0) {
            throw BusinessException.notFound("SKU 不存在");
        }
        recomputeAggregate(productId);
        productCatalogCache.evictProduct(productId);
    }

    /** 回写商品展示价（最低 SKU 价）与汇总库存 */
    private void recomputeAggregate(Long productId) {
        List<ProductSku> skus = productSkuMapper.findByProductId(productId);
        if (skus.isEmpty()) {
            return;
        }
        BigDecimal minPrice = null;
        int totalStock = 0;
        for (ProductSku sku : skus) {
            if (sku.getPrice() != null && (minPrice == null || sku.getPrice().compareTo(minPrice) < 0)) {
                minPrice = sku.getPrice();
            }
            if (sku.getStock() != null) {
                totalStock += sku.getStock();
            }
        }
        productMapper.updateSkuAggregate(productId, minPrice == null ? BigDecimal.ZERO : minPrice, totalStock);
    }

    private String buildCombinationKey(Set<String> specNames, Map<String, String> selections) {
        StringBuilder builder = new StringBuilder();
        for (String specName : specNames) {
            builder.append(specName).append('=').append(selections.get(specName)).append('\u0001');
        }
        return builder.toString();
    }

    private String requireText(String value, String label, int maxLength) {
        String text = value == null ? "" : value.trim();
        if (text.isEmpty()) {
            throw BusinessException.badRequest(label + "不能为空");
        }
        if (text.length() > maxLength) {
            throw BusinessException.badRequest(label + "不能超过 " + maxLength + " 个字符");
        }
        return text;
    }

    private BigDecimal requirePrice(BigDecimal price) {
        if (price == null) {
            throw BusinessException.badRequest("SKU 价格不能为空");
        }
        if (price.compareTo(BigDecimal.ZERO) < 0) {
            throw BusinessException.badRequest("SKU 价格不能为负数");
        }
        return price;
    }

    private Integer requireStock(Integer stock) {
        if (stock == null) {
            throw BusinessException.badRequest("SKU 库存不能为空");
        }
        if (stock < 0) {
            throw BusinessException.badRequest("SKU 库存不能为负数");
        }
        return stock;
    }

    private int normalizeStatus(Integer status) {
        if (status == null) {
            return 1;
        }
        if (status != 0 && status != 1) {
            throw BusinessException.badRequest("SKU 状态不正确");
        }
        return status;
    }

    private String normalizeSkuCode(String skuCode) {
        if (skuCode == null) {
            return null;
        }
        String value = skuCode.trim();
        if (value.isEmpty()) {
            return null;
        }
        if (value.length() > 64) {
            throw BusinessException.badRequest("SKU 编码不能超过 64 个字符");
        }
        return value;
    }

    private String normalizeImage(String image) {
        if (image == null) {
            return null;
        }
        String value = image.trim();
        if (value.length() > 500) {
            throw BusinessException.badRequest("SKU 图片地址不能超过 500 个字符");
        }
        return value.isEmpty() ? null : value;
    }
}
