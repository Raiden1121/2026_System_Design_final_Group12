package edu.ncu.systemdesign;

import edu.ncu.systemdesign.common.AppException;
import edu.ncu.systemdesign.common.UploadStorage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UploadStorageTest {
    @TempDir Path directory;

    @Test
    void storesAnImageUnderANameIndependentOfTheClientPath() throws Exception {
        UploadStorage storage = new UploadStorage(directory.toString());
        String path = storage.save(new MockMultipartFile("image", "../../private.jpg", "image/jpeg", new byte[] {1, 2, 3}));
        assertThat(path).startsWith("/uploads/").endsWith(".jpg");
        assertThat(path).doesNotContain("private");
        assertThat(Files.readAllBytes(directory.resolve(path.substring("/uploads/".length()))))
                .containsExactly(1, 2, 3);
        storage.delete(path);
        assertThat(directory.resolve(path.substring("/uploads/".length()))).doesNotExist();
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
}
