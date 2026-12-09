package edu.ncu.systemdesign.common;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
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
        byte[] rawData;
        try {
            rawData = file.getBytes();
        } catch (IOException error) {
            throw new AppException(HttpStatus.BAD_REQUEST, "讀取圖片失敗");
        }
        validateImage(rawData, file.getContentType());
        String filename = UUID.randomUUID() + extension;
        Path destination = root.resolve(filename);
        try {
            Files.write(destination, rawData);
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

    private static void validateImage(byte[] rawData, String contentType) {
        String detected = detectImageType(rawData);
        boolean matches = contentType.equals(detected)
                || ("image/heic".equals(contentType) && "image/heif".equals(detected))
                || ("image/heif".equals(contentType) && "image/heic".equals(detected));
        if (!matches) throw new AppException(HttpStatus.BAD_REQUEST, "圖片內容無效或與格式不符");
    }

    private static String detectImageType(byte[] bytes) {
        if (startsWith(bytes, new byte[] {(byte) 0xff, (byte) 0xd8, (byte) 0xff})
                && decodesWithImageIo(bytes)) return "image/jpeg";
        if (startsWith(bytes, new byte[] {(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10})
                && decodesWithImageIo(bytes)) return "image/png";
        if (startsWith(bytes, "GIF87a".getBytes(StandardCharsets.US_ASCII))
                || startsWith(bytes, "GIF89a".getBytes(StandardCharsets.US_ASCII))) {
            if (decodesWithImageIo(bytes)) return "image/gif";
        }
        if (isWebp(bytes)) return "image/webp";
        if (isHeif(bytes)) {
            String brand = new String(bytes, 8, 4, StandardCharsets.US_ASCII);
            return SetSupport.HEIC_BRANDS.contains(brand) ? "image/heic" : "image/heif";
        }
        return "";
    }

    private static boolean decodesWithImageIo(byte[] bytes) {
        try {
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(bytes));
            return image != null && image.getWidth() > 0 && image.getHeight() > 0;
        } catch (IOException error) {
            return false;
        }
    }

    private static boolean isWebp(byte[] bytes) {
        if (bytes.length < 20 || !asciiAt(bytes, 0, "RIFF") || !asciiAt(bytes, 8, "WEBP")) return false;
        long declaredLength = Integer.toUnsignedLong(readIntLittleEndian(bytes, 4));
        long chunkLength = Integer.toUnsignedLong(readIntLittleEndian(bytes, 16));
        return declaredLength == bytes.length - 8L && chunkLength >= 4 && chunkLength <= bytes.length - 20L
                && (asciiAt(bytes, 12, "VP8 ") || asciiAt(bytes, 12, "VP8L") || asciiAt(bytes, 12, "VP8X"));
    }

    private static boolean isHeif(byte[] bytes) {
        if (bytes.length < 16 || !asciiAt(bytes, 4, "ftyp")) return false;
        long boxLength = Integer.toUnsignedLong(readIntBigEndian(bytes, 0));
        if (boxLength < 16 || boxLength > bytes.length) return false;
        for (int offset = 8; offset + 4 <= boxLength; offset += 4) {
            String brand = new String(bytes, offset, 4, StandardCharsets.US_ASCII);
            if (SetSupport.HEIF_BRANDS.contains(brand)) return true;
        }
        return false;
    }

    private static boolean startsWith(byte[] value, byte[] prefix) {
        if (value.length < prefix.length) return false;
        for (int index = 0; index < prefix.length; index++) {
            if (value[index] != prefix[index]) return false;
        }
        return true;
    }

    private static boolean asciiAt(byte[] value, int offset, String expected) {
        if (offset < 0 || value.length - offset < expected.length()) return false;
        for (int index = 0; index < expected.length(); index++) {
            if (value[offset + index] != (byte) expected.charAt(index)) return false;
        }
        return true;
    }

    private static int readIntLittleEndian(byte[] value, int offset) {
        return (value[offset] & 0xff) | ((value[offset + 1] & 0xff) << 8)
                | ((value[offset + 2] & 0xff) << 16) | ((value[offset + 3] & 0xff) << 24);
    }

    private static int readIntBigEndian(byte[] value, int offset) {
        return ((value[offset] & 0xff) << 24) | ((value[offset + 1] & 0xff) << 16)
                | ((value[offset + 2] & 0xff) << 8) | (value[offset + 3] & 0xff);
    }

    private static final class SetSupport {
        private static final java.util.Set<String> HEIC_BRANDS = java.util.Set.of("heic", "heix", "hevc", "hevx");
        private static final java.util.Set<String> HEIF_BRANDS = java.util.Set.of(
                "heic", "heix", "hevc", "hevx", "mif1", "msf1", "avif", "avis");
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

    public String mimeTypeForPath(String publicPath) {
        String filename = publicPath == null ? "" : Path.of(publicPath).getFileName().toString();
        int extensionStart = filename.lastIndexOf('.');
        if (extensionStart < 0) return null;
        String extension = filename.substring(extensionStart).toLowerCase();
        return EXTENSIONS.entrySet().stream().filter(entry -> entry.getValue().equals(extension))
                .map(Map.Entry::getKey).findFirst().orElse(null);
    }

    public Path root() { return root; }
}
