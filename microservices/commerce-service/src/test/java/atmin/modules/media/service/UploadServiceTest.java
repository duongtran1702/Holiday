package atmin.modules.media.service;

import com.cloudinary.Cloudinary;
import com.cloudinary.Uploader;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class UploadServiceTest {

    @Test
    void rejectsSpoofedImageHeaderEvenWithPngExtension() {
        UploadService service = new UploadService(mock(Cloudinary.class));
        MockMultipartFile spoofed = new MockMultipartFile(
                "file", "evil.png", "image/png", "<?php echo 'hack'; ?>".getBytes());

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> service.uploadFile(spoofed));
        assertTrue(ex.getMessage().contains("JPEG, PNG hoặc WebP"));
    }

    @Test
    void rejectsOversizedFileOver5Mb() {
        UploadService service = new UploadService(mock(Cloudinary.class));
        byte[] oversize = new byte[5 * 1024 * 1024 + 10];
        oversize[0] = (byte) 0xFF;
        oversize[1] = (byte) 0xD8;
        oversize[2] = (byte) 0xFF;
        MockMultipartFile file = new MockMultipartFile("file", "big.jpg", "image/jpeg", oversize);

        assertThrows(IllegalArgumentException.class, () -> service.uploadFile(file));
    }

    @Test
    void acceptsValidJpegPngWebpMagicBytes() throws Exception {
        Cloudinary cloudinary = mock(Cloudinary.class);
        Uploader uploader = mock(Uploader.class);
        when(cloudinary.uploader()).thenReturn(uploader);
        when(uploader.upload(any(byte[].class), anyMap()))
                .thenReturn(Map.of("secure_url", "https://cdn.example.com/ok.webp"));

        UploadService service = new UploadService(cloudinary);

        byte[] jpeg = new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0};
        byte[] png = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00};
        byte[] webp = new byte[]{'R', 'I', 'F', 'F', 0x24, 0x00, 0x00, 0x00, 'W', 'E', 'B', 'P'};

        assertEquals("https://cdn.example.com/ok.webp",
                service.uploadFile(new MockMultipartFile("f", "a.jpg", "application/octet-stream", jpeg)));
        assertEquals("https://cdn.example.com/ok.webp",
                service.uploadFile(new MockMultipartFile("f", "a.png", "application/octet-stream", png)));
        assertEquals("https://cdn.example.com/ok.webp",
                service.uploadFile(new MockMultipartFile("f", "a.webp", "application/octet-stream", webp)));
    }
}
