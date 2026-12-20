package at.capadocapi.service;

import at.capadocapi.mapper.DocumentMapper;
import at.capadocapi.mapper.ShareLinkMapper;
import at.capadocapi.model.dto.DocumentResponseDTO;
import at.capadocapi.model.dto.ShareLinkRequestDTO;
import at.capadocapi.model.dto.ShareLinkResponseDTO;
import at.capadocapi.exception.InvalidShareLinkPasswordException;
import at.capadocapi.exception.ShareLinkExpiredException;
import at.capadocapi.exception.ShareLinkNotFoundException;
import at.capadocapi.exception.DataAccessLayerException;
import at.capadocapi.exception.DocumentNotFoundException;
import at.capadocapi.model.DocumentEntity;
import at.capadocapi.model.ShareLinkEntity;
import at.capadocapi.repository.DocumentRepository;
import at.capadocapi.repository.ShareLinkRepository;
import at.capadocapi.service.Interfaces.ShareLinkService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.dao.DataAccessException;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class ShareLinkServiceImpl implements ShareLinkService {

    private static final String SHORT_CODE_ALPHABET =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";
    private static final int SHORT_CODE_LENGTH = 8;

    private final ShareLinkRepository shareLinkRepository;
    private final DocumentRepository documentRepository;
    private final PasswordEncoder passwordEncoder;
    private final SecureRandom random = new SecureRandom();
    private final DocumentMapper documentMapper;
    private final ShareLinkMapper shareLinkMapper;

    // POST /documents/{documentId}/links or /api/links/create/{documentId}
    @Override
    @Transactional
    public ShareLinkResponseDTO createShareLink(Long documentId, ShareLinkRequestDTO request) {
        final DocumentEntity document;
        try {
            document = documentRepository.findById(documentId)
                    .orElseThrow(() -> new DocumentNotFoundException(documentId));
        } catch (DataAccessException ex) {
            throw dataAccessException("Could not load document " + documentId, ex);
        }

        ShareLinkEntity link = shareLinkMapper.toEntity(request);
        link.setShortCode(generateUniqueShortCode());
        link.setPasswordHash(passwordEncoder.encode(request.getPassword()));

        final ShareLinkEntity savedLink;
        try {
            savedLink = shareLinkRepository.save(link);

            // DocumentEntity owns the join table, so the link must be added on that side
            document.getShareLinks().add(savedLink);
            documentRepository.save(document);
        } catch (DataAccessException ex) {
            throw dataAccessException("Could not create share link for document " + documentId, ex);
        }

        log.info("Created share link id={} with shortCode={} for documentId={}",
                savedLink.getId(), savedLink.getShortCode(), documentId);
        return shareLinkMapper.toResponseDto(savedLink);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ShareLinkResponseDTO> getShareLinksForDocument(Long documentId) {
        final DocumentEntity document;
        try {
            document = documentRepository.findById(documentId)
                    .orElseThrow(() -> new DocumentNotFoundException(documentId));
        } catch (DataAccessException ex) {
            throw dataAccessException("Could not load document " + documentId, ex);
        }

        if (document.getShareLinks() == null) {
            log.debug("No share links found for documentId={}", documentId);
            return List.of();
        }
        log.debug("Returning {} share link(s) for documentId={}", document.getShareLinks().size(), documentId);
        return document.getShareLinks().stream()
                .map(shareLinkMapper::toResponseDto)
                .toList();
    }

    // GET /links/{shortCode}?password=...
    @Override
    @Transactional(readOnly = true)
    public List<DocumentResponseDTO> resolveLink(String shortCode, String password) {
        ShareLinkEntity link = shareLinkRepository.findByShortCode(shortCode)
                .orElseThrow(() -> new ShareLinkNotFoundException(shortCode));

        if (link.getExpiryDate().isBefore(LocalDateTime.now())) {
            log.warn("Share link shortCode={} is expired (expiryDate={})", shortCode, link.getExpiryDate());
            throw new ShareLinkExpiredException(shortCode);
        }

        if (!passwordEncoder.matches(password, link.getPasswordHash())) {
            log.warn("Invalid password provided for share link shortCode={}", shortCode);
            throw new InvalidShareLinkPasswordException();
        }

        log.info("Resolved share link shortCode={} ({} document(s))", shortCode, link.getDocuments().size());
        return link.getDocuments().stream()
                .map(documentMapper::toResponseDto)
                .toList();
    }

    // DELETE /links/{id}
    @Override
    @Transactional
    public void deleteShareLink(Long id) {
        final ShareLinkEntity link;
        try {
            link = shareLinkRepository.findById(id)
                    .orElseThrow(() -> new IllegalArgumentException("Share link not found with id: " + id));

            // remove the association from the owning side first, otherwise the
            // join-table foreign key stops the delete from succeeding
            for (DocumentEntity document : link.getDocuments()) {
                document.getShareLinks().remove(link);
                documentRepository.save(document);
            }

            shareLinkRepository.delete(link);
            log.info("Deleted share link id={}", id);
        } catch (DataAccessException ex) {
            throw dataAccessException("Could not delete share link " + id, ex);
        }
    }

    private DataAccessLayerException dataAccessException(String message, DataAccessException cause) {
        log.error(message, cause);
        return new DataAccessLayerException(message, cause);
    }

    private String generateUniqueShortCode() {
        String shortCode;
        do {
            shortCode = generateRandomShortCode();
        } while (shareLinkRepository.existsByShortCode(shortCode));
        return shortCode;
    }

    private String generateRandomShortCode() {
        StringBuilder sb = new StringBuilder(SHORT_CODE_LENGTH);
        for (int i = 0; i < SHORT_CODE_LENGTH; i++) {
            sb.append(SHORT_CODE_ALPHABET.charAt(random.nextInt(SHORT_CODE_ALPHABET.length())));
        }
        return sb.toString();
    }
}