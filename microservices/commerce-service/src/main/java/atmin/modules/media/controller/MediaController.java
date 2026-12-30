package atmin.modules.media.controller;

import atmin.modules.media.service.IMediaUploadService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

@RestController
@RequiredArgsConstructor
public class MediaController {

    private final IMediaUploadService mediaUploadService;

    @PostMapping({"/api/v1/media/upload", "/api/v1/internal/media/upload"})
    public ResponseEntity<Map<String, String>> uploadMedia(@RequestParam("file") MultipartFile file) {
        String url = mediaUploadService.uploadFile(file);
        return ResponseEntity.ok(Map.of("mediaUrl", url));
    }
}