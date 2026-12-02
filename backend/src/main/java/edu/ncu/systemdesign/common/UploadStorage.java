package edu.ncu.systemdesign.common;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;

@Component
public class UploadStorage {
    private static final long MAX_IMAGE_BYTES = 10L * 1024 * 1024;
    private static final Map<String, String> EXTENSIONS = Map.of(
            "image/jpeg", ".jpg", "image/png", ".png", "image/webp", ".webp",
            "image/gif", ".gif", "image/heic", ".heic", "image/heif", ".heif");
    private final Path root;

    public UploadStorage(@Value("${app.upload-dir}") String directory) {
        root = Path.of(directory).toAbsolutePath().normalize();
        try {
            Files.createDirectories(root);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot create upload directory: " + root, e);
        }
    }

    public String save(MultipartFile file) {
        String extension = EXTENSIONS.get(file.getContentType());
        if (extension == null) throw new AppException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "不支援的圖片格式");
        if (file.isEmpty()) throw new AppException(HttpStatus.BAD_REQUEST, "圖片不可為空");
        if (file.getSize() > MAX_IMAGE_BYTES) {
            throw new AppException(HttpStatus.PAYLOAD_TOO_LARGE, "上傳檔案超過大小限制");
        }
        String filename = UUID.randomUUID() + extension;
        Path destination = root.resolve(filename);
        try (InputStream stream = file.getInputStream()) {
            Files.copy(stream, destination);
        } catch (IOException e) {
            try {
                Files.deleteIfExists(destination);
            } catch (IOException cleanupError) {
                e.addSuppressed(cleanupError);
            }
            throw new AppException(HttpStatus.INTERNAL_SERVER_ERROR, "儲存圖片失敗");
        }
        return "/uploads/" + filename;
    }

    public void delete(String publicPath) {
        if (publicPath == null || !publicPath.startsWith("/uploads/")) {
            throw new AppException(HttpStatus.BAD_REQUEST, "上傳路徑無效");
        }
        String filename = publicPath.substring("/uploads/".length());
        if (filename.isBlank() || filename.equals(".") || filename.equals("..")
                || filename.contains("/") || filename.contains("\\")) {
            throw new AppException(HttpStatus.BAD_REQUEST, "上傳路徑無效");
        }
        try {
            Files.deleteIfExists(root.resolve(filename));
        } catch (IOException e) {
            throw new AppException(HttpStatus.INTERNAL_SERVER_ERROR, "刪除圖片失敗");
        }
    }

    public Path root() { return root; }
}
