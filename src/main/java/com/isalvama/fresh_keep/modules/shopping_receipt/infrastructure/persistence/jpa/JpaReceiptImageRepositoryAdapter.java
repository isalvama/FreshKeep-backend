package com.isalvama.fresh_keep.modules.shopping_receipt.infrastructure.persistence.jpa;

import com.isalvama.fresh_keep.modules.shopping_receipt.application.port.out.ReceiptImageRepositoryPort;
import com.isalvama.fresh_keep.modules.shopping_receipt.domain.model.ReceiptImage;
import com.isalvama.fresh_keep.modules.shopping_receipt.domain.model.value_object.ReceiptImageId;
import com.isalvama.fresh_keep.modules.shopping_receipt.infrastructure.exception.ReceiptImagePersistenceException;
import com.isalvama.fresh_keep.modules.shopping_receipt.infrastructure.persistence.jpa.mapper.ReceiptImageMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
@RequiredArgsConstructor
@Slf4j
public class JpaReceiptImageRepositoryAdapter implements ReceiptImageRepositoryPort {
    private final JpaSpringDataReceiptImageRepository jpaRepository;
    private final ReceiptImageMapper mapper;

    @Override
    public void save(ReceiptImage receiptImage) {
        try {
            jpaRepository.saveAndFlush(mapper.toEntity(receiptImage));
        } catch (DataAccessException e) {
            log.error("Failed to persist Receipt Image with id {}", receiptImage.getId(), e);
            throw new ReceiptImagePersistenceException("Failed to persist Receipt Image with id " + receiptImage.getId().toString(), e);
        }
    }

    @Override
    public Optional<ReceiptImage> findById(ReceiptImageId id) {
        try {
        return jpaRepository.findById(id.value()).map(mapper::toDomain);
        } catch (DataAccessException e) {
            log.error("Failed to retrieve Receipt Image with id {}", id, e);
            throw new ReceiptImagePersistenceException("Failed to retrieve Receipt Image with id " + id, e);
        }
    }


}
