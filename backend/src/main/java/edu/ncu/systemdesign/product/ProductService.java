package edu.ncu.systemdesign.product;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.ncu.systemdesign.auth.Member;
import edu.ncu.systemdesign.auth.MemberRepository;
import edu.ncu.systemdesign.carbon.CarbonEstimationService;
import edu.ncu.systemdesign.common.AppException;
import edu.ncu.systemdesign.common.UploadStorage;
import edu.ncu.systemdesign.favorite.FavoriteRepository;
import edu.ncu.systemdesign.transaction.TransactionRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class ProductService {
    private final ItemRepository products;
    private final ItemImageRepository itemImages;
    private final FavoriteRepository favorites;
    private final TransactionRepository transactions;
    private final MemberRepository users;
    private final UploadStorage uploads;
    private final ObjectMapper json;
    private final CarbonEstimationService carbon;

    public ProductService(ItemRepository products, ItemImageRepository itemImages, FavoriteRepository favorites,
            TransactionRepository transactions, MemberRepository users, UploadStorage uploads, ObjectMapper json,
            CarbonEstimationService carbon) {
        this.products = products;
        this.itemImages = itemImages;
        this.favorites = favorites;
        this.transactions = transactions;
        this.users = users;
        this.uploads = uploads;
        this.json = json;
        this.carbon = carbon;
    }

    @Transactional(readOnly = true)
    public List<ProductDtos.ProductView> list(Integer sellerId, Integer excludeUserId) {
        List<Item> found = sellerId == null
                ? products.findByDeletedFalseAndStatusOrderByReservedAscCreatedAtDesc("active")
                : products.findBySellerIdAndDeletedFalseAndStatusNotOrderByReservedAscCreatedAtDesc(sellerId, "sold");
        return views(found.stream().filter(product -> excludeUserId == null
                || !product.getSeller().getId().equals(excludeUserId)).toList());
    }

    @Transactional(readOnly = true)
    public List<ProductDtos.ProductView> mine(int userId) {
        return views(products.findBySellerIdAndDeletedFalseOrderByCreatedAtDesc(userId));
    }

    @Transactional(readOnly = true)
    public ProductDtos.ProductView get(int id) {
        Item product = activeProduct(id);
        return view(product);
    }

    @Transactional
    public ProductDtos.ProductView create(int sellerId, Map<String, String> fields, List<MultipartFile> images) {
        String title = required(fields.get("title"), "請提供商品名稱");
        int price = parsePrice(fields.get("price"), true);
        String description = required(fields.get("description"), "請提供商品描述");
        String category = required(fields.get("category"), "請提供商品分類");
        validatePublishStatus(fields);
        checkImageCount(images.size());
        Member seller = users.findById(sellerId)
                .orElseThrow(() -> new AppException(HttpStatus.UNAUTHORIZED, "需要登入"));
        Item product = new Item();
        product.setStatus("preparing");
        if (!seller.submitListing(product)) throw new AppException(HttpStatus.BAD_REQUEST, "無法建立商品");
        product.setTitle(title);
        product.setPrice(price);
        product.setDescription(description);
        product.setCategory(category);
        product.setLocation(fields.get("location"));
        product.setCondition(valueOr(fields.get("condition"), "全新"));
        product.setDeliveryMethod(valueOr(fields.get("deliveryMethod"), "面交"));
        product.setNegotiable(Boolean.parseBoolean(fields.get("negotiable")));
        List<String> imagePaths = saveImages(images);
        product.setImages(writeImages(imagePaths));
        product.replaceImageRecords(imageRecords(imagePaths));
        List<String> validationErrors = product.validateItemInfo();
        if (!validationErrors.isEmpty()) {
            throw new AppException(HttpStatus.BAD_REQUEST, String.join("、", validationErrors));
        }
        if (!product.publish()) throw new AppException(HttpStatus.BAD_REQUEST, "商品資料無效，無法上架");
        Item saved = products.saveAndFlush(product);
        carbon.triggerEstimation(saved);
        return view(saved);
    }

    @Transactional
    public ProductDtos.ProductView update(int sellerId, int id, Map<String, String> fields,
            List<MultipartFile> images) {
        Item product = ownedProduct(sellerId, id);
        String previousTitle = product.getTitle();
        String previousCategory = product.getCategory();
        String previousDescription = product.getDescription();
        String previousCondition = product.getCondition();
        List<String> oldImages = readImages(product.getImages());
        List<String> imageOrder = fields.containsKey("imageOrder")
                ? parseImageList(fields.get("imageOrder"), "圖片順序格式無效") : null;
        List<String> retained = fields.containsKey("existingImages")
                ? parseImageList(fields.get("existingImages"), "既有圖片格式無效") : null;
        validateImages(oldImages, retained, imageOrder, images.size());

        if (fields.containsKey("title")) product.setTitle(required(fields.get("title"), "請提供商品名稱"));
        if (fields.containsKey("price")) product.setPrice(parsePrice(fields.get("price"), true));
        if (fields.containsKey("description")) product.setDescription(required(fields.get("description"), "請提供商品描述"));
        if (fields.containsKey("category")) product.setCategory(required(fields.get("category"), "請提供商品分類"));
        if (fields.containsKey("status")) {
            String status = required(fields.get("status"), "商品狀態無效");
            if (!"active".equals(status)) throw new AppException(HttpStatus.BAD_REQUEST, "只能透過確認購買請求變更商品狀態");
            if (transactions.existsByProductIdAndStatusIn(id, List.of("confirmed", "completed"))) {
                throw new AppException(HttpStatus.BAD_REQUEST, "已成交商品不能重新上架");
            }
            product.setStatus(status);
        }
        if (fields.containsKey("location")) product.setLocation(fields.get("location"));
        if (fields.containsKey("condition")) product.setCondition(required(fields.get("condition"), "商品狀況無效"));
        if (fields.containsKey("deliveryMethod")) product.setDeliveryMethod(required(fields.get("deliveryMethod"), "交付方式無效"));
        if (fields.containsKey("negotiable")) product.setNegotiable(Boolean.parseBoolean(fields.get("negotiable")));

        boolean carbonInputsChanged = !Objects.equals(previousTitle, product.getTitle())
                || !Objects.equals(previousCategory, product.getCategory())
                || !Objects.equals(previousDescription, product.getDescription())
                || !Objects.equals(previousCondition, product.getCondition());
        if (carbonInputsChanged) product.startCarbonEstimation();

        List<String> newImages = saveImages(images);
        List<String> finalImages;
        if (imageOrder != null) {
            finalImages = imageOrder.stream().map(token -> token.startsWith("new-token-")
                    ? newImages.get(Integer.parseInt(token.substring("new-token-".length()))) : token).toList();
        } else {
            finalImages = new ArrayList<>(retained == null ? oldImages : retained);
            finalImages.addAll(newImages);
        }
        checkImageCount(finalImages.size());
        product.setImages(writeImages(finalImages));
        itemImages.shiftDisplayOrdersForReplacement(id);
        product.replaceImageRecords(imageRecords(finalImages));
        Item saved = products.saveAndFlush(product);
        if (carbonInputsChanged) carbon.triggerEstimation(saved);
        return view(saved);
    }

    @Transactional
    public ProductDtos.ProductView toggleReserve(int sellerId, int id) {
        Item product = ownedProduct(sellerId, id);
        product.setReserved(!product.isReserved());
        return view(products.saveAndFlush(product));
    }

    @Transactional
    public ProductDtos.Message delete(int sellerId, int id) {
        Item product = ownedProduct(sellerId, id);
        product.setDeleted(true);
        products.saveAndFlush(product);
        return new ProductDtos.Message("Product deleted");
    }

    @Transactional
    public ProductDtos.DeleteSoldResult deleteSold(int sellerId) {
        int count = products.softDeleteSoldBySellerId(sellerId);
        return new ProductDtos.DeleteSoldResult("All sold products deleted", count);
    }

    @Transactional(readOnly = true)
    public ProductDtos.ProductView view(Item product) {
        return ProductDtos.ProductView.from(product, favorites.countByProductId(product.getId()));
    }

    private List<ProductDtos.ProductView> views(List<Item> found) {
        if (found.isEmpty()) return List.of();
        List<Integer> ids = found.stream().map(Item::getId).toList();
        Map<Integer, Long> counts = favorites.countForProducts(ids).stream()
                .collect(Collectors.toMap(row -> ((Number) row[0]).intValue(),
                        row -> ((Number) row[1]).longValue()));
        return found.stream().map(product -> ProductDtos.ProductView.from(product,
                counts.getOrDefault(product.getId(), 0L))).toList();
    }

    private Item activeProduct(int id) {
        Item product = products.findById(id)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Product not found"));
        if (product.isDeleted()) throw new AppException(HttpStatus.NOT_FOUND, "Product not found");
        return product;
    }

    private Item ownedProduct(int sellerId, int id) {
        Item product = products.findLockedById(id)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Product not found"));
        if (product.isDeleted()) throw new AppException(HttpStatus.NOT_FOUND, "Product not found");
        if (!product.getSeller().getId().equals(sellerId)) {
            throw new AppException(HttpStatus.FORBIDDEN, "Unauthorized");
        }
        return product;
    }

    private static String required(String value, String message) {
        if (value == null || value.isBlank()) throw new AppException(HttpStatus.BAD_REQUEST, message);
        return value.trim();
    }

    private static String valueOr(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }

    private static void validatePublishStatus(Map<String, String> fields) {
        if (fields.containsKey("status") && !"active".equals(fields.get("status"))) {
            throw new AppException(HttpStatus.BAD_REQUEST, "新商品只能透過發布流程上架");
        }
    }

    private static int parsePrice(String value, boolean required) {
        if (value == null || value.isBlank()) {
            if (required) throw new AppException(HttpStatus.BAD_REQUEST, "請提供商品價格");
            return 0;
        }
        try {
            int price = Integer.parseInt(value);
            if (price < 0) throw new NumberFormatException("negative");
            return price;
        } catch (NumberFormatException error) {
            throw new AppException(HttpStatus.BAD_REQUEST, "商品價格無效");
        }
    }

    private static void checkImageCount(int count) {
        if (count < 1) throw new AppException(HttpStatus.BAD_REQUEST, "至少上傳 1 張圖片");
        if (count > 5) throw new AppException(HttpStatus.BAD_REQUEST, "最多上傳 5 張圖片");
    }

    private void validateImages(List<String> old, List<String> retained, List<String> order, int newCount) {
        if (newCount > 5) throw new AppException(HttpStatus.BAD_REQUEST, "最多上傳 5 張新圖片");
        if (retained != null && (!old.containsAll(retained) || new HashSet<>(retained).size() != retained.size())) {
            throw new AppException(HttpStatus.BAD_REQUEST, "既有圖片不屬於此商品");
        }
        if (order == null) {
            checkImageCount((retained == null ? old.size() : retained.size()) + newCount);
            return;
        }
        checkImageCount(order.size());
        Set<String> usedOld = new HashSet<>();
        Set<Integer> usedNew = new HashSet<>();
        for (String token : order) {
            if (token.startsWith("new-token-")) {
                try {
                    int index = Integer.parseInt(token.substring("new-token-".length()));
                    if (index < 0 || index >= newCount || !usedNew.add(index)) throw new NumberFormatException();
                } catch (NumberFormatException error) {
                    throw new AppException(HttpStatus.BAD_REQUEST, "圖片順序格式無效");
                }
            } else if (!old.contains(token) || !usedOld.add(token)
                    || retained != null && !retained.contains(token)) {
                throw new AppException(HttpStatus.BAD_REQUEST, "圖片順序包含不屬於此商品的圖片");
            }
        }
        if (usedNew.size() != newCount) throw new AppException(HttpStatus.BAD_REQUEST, "圖片順序缺少新圖片");
        if (retained != null && usedOld.size() != retained.size()) {
            throw new AppException(HttpStatus.BAD_REQUEST, "圖片順序缺少既有圖片");
        }
    }

    private List<ItemImage> imageRecords(List<String> paths) {
        List<ItemImage> records = new ArrayList<>();
        for (int index = 0; index < paths.size(); index++) {
            ItemImage record = new ItemImage();
            record.storeImage(paths.get(index), uploads.mimeTypeForPath(paths.get(index)), index);
            if (!record.validateImage()) throw new AppException(HttpStatus.BAD_REQUEST, "商品圖片資料無效");
            records.add(record);
        }
        return records;
    }

    private List<String> saveImages(List<MultipartFile> images) {
        List<String> paths = new ArrayList<>();
        for (MultipartFile image : images) {
            String path = uploads.save(image);
            paths.add(path);
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void afterCompletion(int status) {
                    if (status != STATUS_COMMITTED) uploads.delete(path);
                }
            });
        }
        return paths;
    }

    private List<String> readImages(String value) {
        return parseImageList(value, "商品圖片資料無效");
    }

    private List<String> parseImageList(String value, String errorMessage) {
        try {
            JsonNode node = json.readTree(value);
            if (!node.isArray()) throw new IllegalArgumentException();
            List<String> values = new ArrayList<>();
            for (JsonNode item : node) {
                if (!item.isTextual()) throw new IllegalArgumentException();
                values.add(item.asText());
            }
            return values;
        } catch (JsonProcessingException | IllegalArgumentException error) {
            throw new AppException(HttpStatus.BAD_REQUEST, errorMessage);
        }
    }

    private String writeImages(List<String> images) {
        try { return json.writeValueAsString(images); }
        catch (JsonProcessingException error) { throw new IllegalStateException(error); }
    }
}
