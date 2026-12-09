package com.isalvama.fresh_keep.modules.shopping_receipt.infrastructure.persistence.jpa;

import com.isalvama.fresh_keep.modules.shopping_receipt.application.port.out.ShoppingReceiptRepositoryPort;
import com.isalvama.fresh_keep.modules.shopping_receipt.domain.model.ShoppingReceipt;
import com.isalvama.fresh_keep.modules.shopping_receipt.domain.model.value_object.ShoppingReceiptId;
import com.isalvama.fresh_keep.modules.shopping_receipt.infrastructure.exception.ShoppingReceiptPersistenceException;
import com.isalvama.fresh_keep.modules.shopping_receipt.infrastructure.persistence.jpa.entity.JpaShoppingReceiptEntity;
import com.isalvama.fresh_keep.modules.shopping_receipt.infrastructure.persistence.jpa.mapper.ShoppingReceiptMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
@Slf4j
public class JpaShoppingReceiptRepositoryAdapter implements ShoppingReceiptRepositoryPort {
    private final JpaSpringDataShoppingReceiptRepository jpaRepository;
    private final ShoppingReceiptMapper shoppingReceiptMapper;

    @Override
    public void save(ShoppingReceipt shoppingReceipt) {
        try {
            jpaRepository.saveAndFlush(shoppingReceiptMapper.toEntity(shoppingReceipt));
        } catch (DataAccessException e) {
            log.error("Failed to persist Shopping Receipt with id {}", shoppingReceipt.getId().toString(), e);
            throw new ShoppingReceiptPersistenceException("Failed to persist Shopping Receipt with id " + shoppingReceipt.getId().toString(), e);
        }
    }

    @Override
    public void update(ShoppingReceipt shoppingReceipt) {
        try {
            jpaRepository.findById(shoppingReceipt.getId().value())
                    .map(entity -> {
                    entity.update(
                            shoppingReceipt.getPurchaseDate().atStartOfDay(ZoneOffset.UTC).toInstant(),
                            shoppingReceipt.getStoreName(),
                            shoppingReceipt.getStatus()
                    );
                    jpaRepository.saveAndFlush(entity);
                    return entity;
                }).orElseThrow(() -> new ShoppingReceiptPersistenceException("shopping receipt with id " + shoppingReceipt.getId() + " not found. Unable to perform the update."));
        } catch (DataAccessException e) {
            log.error("Failed to update Shopping Receipt with id {}", shoppingReceipt.getId().toString(), e);
            throw new ShoppingReceiptPersistenceException("Failed to update Shopping Receipt with id " + shoppingReceipt.getId().toString(), e);
        }
    }

    @Override
    public Optional<LocalDate> getShoppingDate(ShoppingReceiptId shoppingReceiptId) {
        try {
        Optional<Instant> shoppingDate = jpaRepository.getShoppingDateById(shoppingReceiptId.value());
        return shoppingDate.map(instant -> LocalDate.ofInstant(instant, ZoneOffset.UTC));
        } catch (DataAccessException e) {
            log.error("Failed to retrieve shopping date from the Shopping Receipt with id {}", shoppingReceiptId, e);
            throw new ShoppingReceiptPersistenceException("Failed to retrieve shopping date from the Shopping Receipt with id " + shoppingReceiptId, e);
        }
    }

    @Override
    public Optional<ShoppingReceipt> getById(ShoppingReceiptId id) {
        try {
        Optional<JpaShoppingReceiptEntity> shoppingReceiptEntity = jpaRepository.findById(id.value());
        return shoppingReceiptEntity.map(shoppingReceiptMapper::toDomain);
        } catch (DataAccessException e) {
            log.error("Failed to retrieve Shopping Receipt with id {}", id, e);
            throw new ShoppingReceiptPersistenceException("Failed to retrieve Shopping Receipt with id " + id, e);
        }
    }
}
