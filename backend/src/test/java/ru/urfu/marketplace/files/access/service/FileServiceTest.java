package ru.urfu.marketplace.files.access.service;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import ru.urfu.marketplace.files.access.entity.StoredFile;
import ru.urfu.marketplace.files.access.repository.StoredFileRepository;
import ru.urfu.marketplace.files.storage.FileStorage;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class FileServiceTest {
    @Test
    void neitherOwnershipNorAdminRoleBypassesMissingPolicy() {
        var files = mock(StoredFileRepository.class);
        var storage = mock(FileStorage.class);
        var service = new FileService(files, storage, List.of());
        var owner = UUID.randomUUID();
        var id = UUID.randomUUID();
        var document = new StoredFile(id, owner, "key", "scan.pdf", "application/pdf", 100, "hash", "PASSPORT");
        when(files.findById(id)).thenReturn(Optional.of(document));

        var ownerError = assertThrows(ResponseStatusException.class, () -> service.download(owner, false, id));
        var adminError = assertThrows(ResponseStatusException.class, () -> service.download(UUID.randomUUID(), true, id));
        assertEquals(HttpStatus.FORBIDDEN, ownerError.getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, adminError.getStatusCode());
        verifyNoInteractions(storage);
    }
}
