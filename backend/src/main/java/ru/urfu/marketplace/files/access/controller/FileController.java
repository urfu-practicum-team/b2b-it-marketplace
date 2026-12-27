package ru.urfu.marketplace.files.access.controller;

import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import ru.urfu.marketplace.files.access.dto.FileMeta;
import ru.urfu.marketplace.files.access.service.FileService;
import ru.urfu.marketplace.users.identity.entity.UserRole;
import ru.urfu.marketplace.users.identity.service.CurrentUser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/files")
public class FileController {
    private final FileService files;

    public FileController(FileService files) { this.files = files; }

    @PostMapping(consumes = "multipart/form-data")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('EXECUTOR') or (hasRole('CUSTOMER') and #purpose == 'DISPUTE')")
    public FileMeta upload(@AuthenticationPrincipal CurrentUser user, @RequestParam MultipartFile file,
                           @RequestParam String purpose) throws IOException {
        return files.upload(user.id(), file, purpose);
    }

    @GetMapping("/{id}")
    public ResponseEntity<Resource> download(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id) {
        var download = files.download(user.id(), user.role() == UserRole.ADMIN, id);
        var attachment = ContentDisposition.attachment().filename(download.originalName(), StandardCharsets.UTF_8).build();
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, attachment.toString())
                .contentType(MediaType.APPLICATION_OCTET_STREAM).body(download.content());
    }
}
