package edu.ncu.systemdesign;

import edu.ncu.systemdesign.common.AppException;
import edu.ncu.systemdesign.common.UploadStorage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UploadStorageTest {
    @TempDir Path directory;

    @Test
    void storesAnImageUnderANameIndependentOfTheClientPath() throws Exception {
        UploadStorage storage = new UploadStorage(directory.toString());
        byte[] png = tinyPng();
        String path = storage.save(new MockMultipartFile("image", "../../private.png", "image/png", png));
        assertThat(path).startsWith("/uploads/").endsWith(".png");
        assertThat(path).doesNotContain("private");
        assertThat(Files.readAllBytes(directory.resolve(path.substring("/uploads/".length()))))
                .containsExactly(png);
        storage.delete(path);
        assertThat(directory.resolve(path.substring("/uploads/".length()))).doesNotExist();
    }

    @Test
    void rejectsBytesThatDoNotMatchTheDeclaredImageFormat() {
        UploadStorage storage = new UploadStorage(directory.toString());
        assertThatThrownBy(() -> storage.save(new MockMultipartFile(
                "image", "fake.png", "image/png", new byte[] {1, 2, 3})))
                .isInstanceOf(AppException.class)
                .satisfies(error -> assertThat(((AppException) error).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void rejectsAnEmptyImageEvenWhenItsMediaTypeIsSupported() {
        UploadStorage storage = new UploadStorage(directory.toString());
        assertThatThrownBy(() -> storage.save(new MockMultipartFile(
                "image", "empty.png", "image/png", new byte[0])))
                .isInstanceOf(AppException.class)
                .satisfies(error -> assertThat(((AppException) error).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void rejectsUnsupportedAndOversizedFiles() {
        UploadStorage storage = new UploadStorage(directory.toString());
        assertThatThrownBy(() -> storage.save(new MockMultipartFile("image", "note.txt", "text/plain", new byte[] {1})))
                .isInstanceOf(AppException.class)
                .satisfies(error -> assertThat(((AppException) error).getStatus()).isEqualTo(HttpStatus.UNSUPPORTED_MEDIA_TYPE));
        assertThatThrownBy(() -> storage.save(new MockMultipartFile("image", "large.png", "image/png",
                new byte[10 * 1024 * 1024 + 1])))
                .isInstanceOf(AppException.class)
                .satisfies(error -> assertThat(((AppException) error).getStatus()).isEqualTo(HttpStatus.PAYLOAD_TOO_LARGE));
    }

    @Test
    void deleteRejectsParentDirectoryTraversal() {
        UploadStorage storage = new UploadStorage(directory.toString());
        assertThatThrownBy(() -> storage.delete("/uploads/.."))
                .isInstanceOf(AppException.class)
                .satisfies(error -> assertThat(((AppException) error).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    private static byte[] tinyPng() throws Exception {
        BufferedImage image = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageIO.write(image, "png", output);
        return output.toByteArray();
    }
}
