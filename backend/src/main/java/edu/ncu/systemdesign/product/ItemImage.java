package edu.ncu.systemdesign.product;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.nio.file.Path;
import java.util.Map;

@Entity
@Table(name = "item_images", uniqueConstraints = @UniqueConstraint(
        name = "item_images_item_order_unique", columnNames = {"item_id", "display_order"}))
public class ItemImage {
    private static final Map<String, String> MIME_TYPES = Map.of(
            "jpg", "image/jpeg", "jpeg", "image/jpeg", "png", "image/png", "webp", "image/webp",
            "gif", "image/gif", "heic", "image/heic", "heif", "image/heif");

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "item_id", nullable = false)
    private Item item;
    @Column(name = "file_name", nullable = false, columnDefinition = "text")
    private String fileName;
    @Column(name = "file_path", nullable = false, columnDefinition = "text")
    private String filePath;
    @Column(name = "mime_type", nullable = false, columnDefinition = "text")
    private String mimeType;
    @Column(name = "display_order", nullable = false)
    private int displayOrder;

    public boolean validateImage() {
        if (fileName == null || fileName.isBlank() || filePath == null || !filePath.startsWith("/uploads/")) return false;
        String pathName = Path.of(filePath).getFileName().toString();
        if (!fileName.equals(pathName) || mimeType == null) return false;
        int extensionStart = fileName.lastIndexOf('.');
        if (extensionStart < 0 || extensionStart == fileName.length() - 1) return false;
        String expectedType = MIME_TYPES.get(fileName.substring(extensionStart + 1).toLowerCase());
        return mimeType.equals(expectedType) && displayOrder >= 0;
    }

    public void storeImage(String path, String contentType, int order) {
        this.filePath = path;
        this.fileName = path == null ? null : Path.of(path).getFileName().toString();
        this.mimeType = contentType;
        this.displayOrder = order;
    }

    public Integer getId() { return id; }
    public Item getItem() { return item; }
    void setItem(Item item) { this.item = item; }
    public String getFileName() { return fileName; }
    public String getFilePath() { return filePath; }
    public String getMimeType() { return mimeType; }
    public int getDisplayOrder() { return displayOrder; }
}
