package vn.edu.fpt.savora.service;

import com.cloudinary.Cloudinary;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Spring Boot service for uploading dish images to Cloudinary.
 */
@Service
@RequiredArgsConstructor
public class CloudinaryUploadService {

    private static final long MAX_FILE_SIZE_BYTES = 5L * 1024 * 1024; // 5MB
    private static final Set<String> ALLOWED_EXTENSIONS = Set.of("jpg", "jpeg", "png", "webp", "gif");
    private static final Set<String> ALLOWED_FOLDERS = Set.of(
            "savora/dishes", "savora/avatars", "savora/banners", "savora/tables", "savora/general"
    );

    private final Cloudinary cloudinary;

    @SuppressWarnings({"rawtypes", "unchecked"})
    public String uploadImage(MultipartFile file, String folder) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Please select an image file to upload.");
        }
        if (file.getSize() > MAX_FILE_SIZE_BYTES) {
            throw new IllegalArgumentException("Image size exceeds the maximum limit of 5MB.");
        }

        // Kiểm tra phần mở rộng file nghiêm ngặt (chống upload SVG/HTML/script)
        String ext = extractValidatedExtension(file.getOriginalFilename());
        String normalizedMime = normalizeMimeType(file.getContentType());
        if (!isMimeCompatibleWithExtension(normalizedMime, ext)) {
            throw new IllegalArgumentException("Only real image files (JPG, PNG, JPEG, GIF, WEBP) are allowed.");
        }

        // Kiểm tra thư mục đích theo whitelist để tránh path traversal trên Cloudinary
        String safeFolder = resolveAllowedFolder(folder);

        try {
            byte[] fileBytes = file.getBytes();
            // Xác thực magic bytes và giải mã ảnh thật trước khi đẩy lên Cloudinary
            validateRealImageBytes(fileBytes, ext);

            Map options = new HashMap();
            options.put("folder", safeFolder);
            options.put("resource_type", "image");
            options.put("allowed_formats", List.of("jpg", "jpeg", "png", "webp", "gif"));
            options.put("use_filename", true);
            options.put("unique_filename", true);

            Map uploadResult = cloudinary.uploader().upload(fileBytes, options);
            Object secureUrl = uploadResult.get("secure_url");
            if (secureUrl == null) {
                secureUrl = uploadResult.get("url");
            }
            return String.valueOf(secureUrl);
        } catch (IOException e) {
            throw new IllegalArgumentException("Failed to upload image to Cloudinary: " + e.getMessage());
        }
    }

    private String extractValidatedExtension(String originalFilename) {
        if (originalFilename == null || originalFilename.isBlank()) {
            throw new IllegalArgumentException("Invalid filename. Only JPG, PNG, JPEG, GIF, WEBP images are allowed.");
        }
        String baseName = originalFilename.replace('\\', '/');
        int slashIdx = baseName.lastIndexOf('/');
        if (slashIdx >= 0) {
            baseName = baseName.substring(slashIdx + 1);
        }
        int dotIdx = baseName.lastIndexOf('.');
        if (dotIdx <= 0 || dotIdx == baseName.length() - 1) {
            throw new IllegalArgumentException("Invalid filename extension. Only JPG, PNG, JPEG, GIF, WEBP are allowed.");
        }
        String ext = baseName.substring(dotIdx + 1).toLowerCase(Locale.ROOT).trim();
        if (!ALLOWED_EXTENSIONS.contains(ext)) {
            throw new IllegalArgumentException("Unsupported image extension '" + ext + "'. Allowed: JPG, PNG, JPEG, GIF, WEBP.");
        }
        return ext;
    }

    private String normalizeMimeType(String contentType) {
        if (contentType == null) {
            return "";
        }
        int semiIdx = contentType.indexOf(';');
        String pure = semiIdx >= 0 ? contentType.substring(0, semiIdx) : contentType;
        return pure.trim().toLowerCase(Locale.ROOT);
    }

    private boolean isMimeCompatibleWithExtension(String mime, String ext) {
        return switch (ext) {
            case "jpg", "jpeg" -> "image/jpeg".equals(mime) || "image/jpg".equals(mime) || "image/pjpeg".equals(mime);
            case "png" -> "image/png".equals(mime);
            case "gif" -> "image/gif".equals(mime);
            case "webp" -> "image/webp".equals(mime);
            default -> false;
        };
    }

    private String resolveAllowedFolder(String folder) {
        if (folder == null || folder.isBlank()) {
            return "savora/dishes";
        }
        String trimmed = folder.trim();
        if (trimmed.contains("..") || trimmed.contains("\\") || trimmed.startsWith("/") || !ALLOWED_FOLDERS.contains(trimmed)) {
            throw new IllegalArgumentException("Upload folder is not in the permitted whitelist.");
        }
        return trimmed;
    }

    private void validateRealImageBytes(byte[] bytes, String ext) throws IOException {
        if (bytes == null || bytes.length < 12) {
            throw new IllegalArgumentException("Uploaded file is corrupted or too small to be a valid image.");
        }
        boolean magicValid = switch (ext) {
            case "jpg", "jpeg" -> (bytes[0] & 0xFF) == 0xFF
                    && (bytes[1] & 0xFF) == 0xD8
                    && (bytes[2] & 0xFF) == 0xFF;
            case "png" -> (bytes[0] & 0xFF) == 0x89
                    && bytes[1] == 'P' && bytes[2] == 'N' && bytes[3] == 'G'
                    && (bytes[4] & 0xFF) == 0x0D && (bytes[5] & 0xFF) == 0x0A
                    && (bytes[6] & 0xFF) == 0x1A && (bytes[7] & 0xFF) == 0x0A;
            case "gif" -> {
                String hdr = new String(bytes, 0, 6, StandardCharsets.US_ASCII);
                yield "GIF87a".equals(hdr) || "GIF89a".equals(hdr);
            }
            case "webp" -> bytes[0] == 'R' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == 'F'
                    && bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P';
            default -> false;
        };

        if (!magicValid) {
            throw new IllegalArgumentException("File content does not match declared image format (" + ext.toUpperCase(Locale.ROOT) + ").");
        }

        if ("webp".equals(ext)) {
            // JDK ImageIO mặc định chưa có codec WebP; kiểm tra thêm chunk header VP8/VP8L/VP8X hợp lệ
            if (bytes.length < 16 || bytes[12] != 'V' || bytes[13] != 'P' || bytes[14] != '8') {
                throw new IllegalArgumentException("Corrupted WEBP image payload.");
            }
            return;
        }

        BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(bytes));
        if (decoded == null || decoded.getWidth() <= 0 || decoded.getHeight() <= 0) {
            throw new IllegalArgumentException("Uploaded file could not be decoded as a valid image.");
        }
    }
}
