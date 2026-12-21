package com.lesofn.archforge.server.admin.controller.cms;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.annotation.SaMode;
import com.lesofn.archforge.common.error.system.SystemException;
import com.lesofn.archforge.infrastructure.annotation.RateLimit;
import com.lesofn.archforge.infrastructure.auth.LoginContext;
import com.lesofn.archforge.infrastructure.auth.stp.StpAdminUtil;
import com.lesofn.archforge.infrastructure.config.ArchForgeProperties;
import com.lesofn.archforge.infrastructure.file.FileStorageService;
import com.lesofn.archforge.infrastructure.file.FileUploadValidator;
import com.lesofn.archforge.user.api.domain.SysFile;
import com.lesofn.archforge.user.api.service.SysFileService;
import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/admin/cms/file")
@SaCheckLogin(type = StpAdminUtil.TYPE)
@RequiredArgsConstructor
public class CmsFileController {

    static final int MAX_FILES_PER_REQUEST = 10;

    private final FileStorageService fileStorageService;
    private final SysFileService sysFileService;
    private final ArchForgeProperties appForgeConfig;

    @Value("${arch-forge.web.public-url:http://localhost:8081}")
    private String webPublicUrl;

    // images uploaded from the article editor: whoever may write articles may upload for them
    @SaCheckPermission(value = {
            "cms:article:add", "cms:article:edit"
    }, mode = SaMode.OR, type = StpAdminUtil.TYPE)
    @RateLimit(key = "admin-cms-file-upload", time = 60, maxCount = 20, limitType = RateLimit.LimitType.USER)
    @PostMapping("/upload")
    public ResponseEntity<Map<String, Object>> uploadMarkdownImage(
            @RequestParam("file[]") MultipartFile[] files) throws IOException {
        if (files != null && files.length > MAX_FILES_PER_REQUEST) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "单次最多上传 " + MAX_FILES_PER_REQUEST + " 个文件");
        }
        Map<String, String> succMap = new HashMap<>();
        List<String> errFiles = new ArrayList<>();
        Long creatorId = LoginContext.getAdminUserId();
        String storageType = appForgeConfig.getFileStorage().getType();

        if (files != null) {
            LocalDate today = LocalDate.now(ZoneId.systemDefault());
            for (MultipartFile file : files) {
                String originalName = file.getOriginalFilename();
                if (!StringUtils.hasText(originalName)) {
                    errFiles.add("unknown");
                    continue;
                }
                try {
                    FileUploadValidator.validateImage(file, appForgeConfig.getFileStorage());
                } catch (SystemException e) {
                    errFiles.add(originalName);
                    continue;
                }
                String extension = FileUploadValidator.extension(originalName);
                String safeContentType = canonicalImageMime(extension);
                String storageName = UUID.randomUUID().toString().replace("-", "") + "." + extension;
                String storagePath = "cms/" + today.getYear() + "/" + today.getMonthValue() + "/" + storageName;
                try (InputStream inputStream = file.getInputStream()) {
                    fileStorageService.upload(storagePath, inputStream, safeContentType, file.getSize());
                }
                SysFile sysFile = new SysFile()
                        .setOriginalName(originalName)
                        .setStorageName(storageName)
                        .setStoragePath(storagePath)
                        .setFileSize(file.getSize())
                        .setContentType(safeContentType)
                        .setExtension(extension)
                        .setStorageType(storageType)
                        .setPublicVisible(true);
                sysFile.setCreatorId(creatorId);
                SysFile saved = sysFileService.create(sysFile);
                succMap.put(originalName, webPublicUrl + "/web/file/" + saved.getFileId());
            }
        }

        Map<String, Object> data = new HashMap<>();
        data.put("errFiles", errFiles);
        data.put("succMap", succMap);

        Map<String, Object> result = new HashMap<>();
        result.put("msg", "");
        result.put("code", 0);
        result.put("data", data);
        return ResponseEntity.ok(result);
    }

    private static String canonicalImageMime(String extension) {
        return switch (extension) {
            case "jpg", "jpeg" -> "image/jpeg";
            case "png" -> "image/png";
            case "gif" -> "image/gif";
            case "webp" -> "image/webp";
            case "bmp" -> "image/bmp";
            default -> "application/octet-stream";
        };
    }
}
