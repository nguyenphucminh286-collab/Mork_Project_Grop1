package vn.edu.fpt.savora.service;

import com.cloudinary.Cloudinary;
import com.cloudinary.Uploader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.Mockito.*;

/**
 * Kiểm thử bảo mật upload ảnh Cloudinary (VĐ-SEC-06 / P1-A):
 * Chặn file SVG/HTML, giả mạo MIME, giả mạo magic bytes, path traversal thư mục
 * và chỉ chấp nhận ảnh thật (PNG, JPG, GIF, WEBP).
 */
@ExtendWith(MockitoExtension.class)
class CloudinaryUploadServiceTest {

    @Mock
    private Cloudinary cloudinary;

    @Mock
    private Uploader uploader;

    private CloudinaryUploadService uploadService;

    @BeforeEach
    void setUp() {
        uploadService = new CloudinaryUploadService(cloudinary);
    }

    private byte[] createRealImageBytes(String format) throws Exception {
        BufferedImage img = new BufferedImage(4, 4, BufferedImage.TYPE_INT_RGB);
        img.setRGB(0, 0, 0xD4AF37);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        assertTrue(ImageIO.write(img, format, out));
        return out.toByteArray();
    }

    private byte[] createValidWebpHeaderPayload() {
        // Header RIFF + 4 bytes size + WEBP + VP8 chunk
        return new byte[]{
                'R', 'I', 'F', 'F',
                0x20, 0x00, 0x00, 0x00,
                'W', 'E', 'B', 'P',
                'V', 'P', '8', ' ',
                0x10, 0x00, 0x00, 0x00
        };
    }

    @Test
    void rejectsSvgAndHtmlDisguisedFiles() {
        MockMultipartFile svgFile = new MockMultipartFile(
                "file",
                "xss.svg",
                "image/svg+xml",
                "<svg xmlns='http://www.w3.org/2000/svg'><script>alert(1)</script></svg>".getBytes(StandardCharsets.UTF_8)
        );
        assertThrows(IllegalArgumentException.class, () -> uploadService.uploadImage(svgFile, "savora/dishes"));

        MockMultipartFile spoofedPng = new MockMultipartFile(
                "file",
                "evil.png",
                "image/png",
                "<html><script>alert(1)</script></html>".getBytes(StandardCharsets.UTF_8)
        );
        assertThrows(IllegalArgumentException.class, () -> uploadService.uploadImage(spoofedPng, "savora/dishes"));

        MockMultipartFile spoofedJpgWithPngMagic = new MockMultipartFile(
                "file",
                "mismatch.jpg",
                "image/jpeg",
                new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0}
        );
        assertThrows(IllegalArgumentException.class, () -> uploadService.uploadImage(spoofedJpgWithPngMagic, "savora/dishes"));
    }

    @Test
    void rejectsDisallowedFoldersAndPathTraversal() throws Exception {
        MockMultipartFile validPng = new MockMultipartFile(
                "file",
                "dish.png",
                "image/png",
                createRealImageBytes("png")
        );

        assertThrows(IllegalArgumentException.class, () -> uploadService.uploadImage(validPng, "../secrets"));
        assertThrows(IllegalArgumentException.class, () -> uploadService.uploadImage(validPng, "unknown/folder"));
        verifyNoInteractions(cloudinary);
    }

    @Test
    void uploadsRealPngJpegAndWebpWithRestrictedCloudinaryOptions() throws Exception {
        when(cloudinary.uploader()).thenReturn(uploader);
        when(uploader.upload(any(byte[].class), anyMap()))
                .thenReturn(Map.of("secure_url", "https://res.cloudinary.com/demo/image/upload/v1/savora/dishes/ok.png"));

        MockMultipartFile realPng = new MockMultipartFile("file", "wagyu.png", "image/png", createRealImageBytes("png"));
        MockMultipartFile realJpg = new MockMultipartFile("file", "wagyu.jpg", "image/jpeg", createRealImageBytes("jpg"));
        MockMultipartFile validWebp = new MockMultipartFile("file", "banner.webp", "image/webp", createValidWebpHeaderPayload());

        String url1 = uploadService.uploadImage(realPng, "savora/dishes");
        String url2 = uploadService.uploadImage(realJpg, null);
        String url3 = uploadService.uploadImage(validWebp, "savora/banners");

        assertTrue(url1.startsWith("https://res.cloudinary.com/"));
        assertTrue(url2.startsWith("https://res.cloudinary.com/"));
        assertTrue(url3.startsWith("https://res.cloudinary.com/"));

        ArgumentCaptor<Map> optionsCaptor = ArgumentCaptor.forClass(Map.class);
        verify(uploader, times(3)).upload(any(byte[].class), optionsCaptor.capture());
        assertEquals("image", optionsCaptor.getAllValues().get(0).get("resource_type"));
        assertEquals("savora/dishes", optionsCaptor.getAllValues().get(1).get("folder"));
        assertNotNull(optionsCaptor.getAllValues().get(0).get("allowed_formats"));
    }
}
