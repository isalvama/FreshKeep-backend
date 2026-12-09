package com.isalvama.fresh_keep.modules.product.infrastructure.persistence.jpa;

import com.isalvama.fresh_keep.modules.product.application.port.out.ProductRepositoryPort;
import com.isalvama.fresh_keep.modules.product.domain.exception.NonExistentProductException;
import com.isalvama.fresh_keep.modules.product.domain.exception.ProductConcurrentlyModifiedException;
import com.isalvama.fresh_keep.modules.product.domain.model.Product;
import com.isalvama.fresh_keep.modules.product.domain.model.value_object.ProductId;
import com.isalvama.fresh_keep.modules.product.infrastructure.exception.ProductPersistenceException;
import com.isalvama.fresh_keep.modules.product.infrastructure.persistence.jpa.entity.JpaProductEntity;
import com.isalvama.fresh_keep.modules.product.infrastructure.persistence.jpa.mapper.ProductMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Repository;

import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

@Repository
@RequiredArgsConstructor
@Slf4j
public class JpaProductRepositoryAdapter implements ProductRepositoryPort {
    private final ProductMapper mapper;
    private final JpaProductSpringDataRepository jpaProductRepository;

    @Override
    public void saveAll(List<Product> products) {
        try {
            List<JpaProductEntity> productEntities = products.stream().map(mapper::toEntity).toList();
            jpaProductRepository.saveAllAndFlush(productEntities);
        } catch (DataAccessException e){
            List<String> productsIds = products.stream().map(p -> p.getId().toString()).toList();
            log.error("Failed to save products with ids {}", String.join(", ", productsIds), e);
            throw new ProductPersistenceException("Failed to save products with ids " + String.join(", ", productsIds), e);
        }
    }

    @Override
    public void save(Product product) {
        try {
            jpaProductRepository.findById(product.getId().value())
                    .map(entity -> {
                                entity.updateProfile(
                                        product.getName().value(),
                                        product.getExpirationDate(),
                                        product.getActualStorageSpotId().value(),
                                        product.getProductType(),
                                        product.getPrice() == null ? null : product.getPrice().amount().value(),
                                        product.getPrice() == null ? null : product.getPrice().currency()
                                );
                                jpaProductRepository.save(entity);
                                return entity;
                            }
                    )
                    .orElseGet(() -> jpaProductRepository.save(mapper.toEntity(product)));
        } catch (DataAccessException e) {
            log.error("Failed to retrieve product data with id {}", product.getId().toString(), e);
            throw new ProductPersistenceException(
                    "Failed to retrieve product data with id " + product.getId().toString(), e);
        }
    }

    @Override
    public void delete(Product product, Clock clock) {
        try {
            JpaProductEntity entity = jpaProductRepository.findById(product.getId().value()).orElseThrow(() -> new NonExistentProductException(
                    "Product with id " + product.getId() + " does not exist."));
            entity.delete(clock.instant());
            jpaProductRepository.saveAndFlush(entity);
        } catch (ObjectOptimisticLockingFailureException e) {
            log.error("Product with id {} was modified or deleted by someone else in the meantime", product.getId().toString(), e);
            throw new ProductConcurrentlyModifiedException(
                    "Product with id " + product.getId() + " was modified or deleted by someone else in the meantime. Please retry.", e);
        } catch (DataAccessException e){
            log.error("Failed to delete product with id {}", product.getId().toString(), e);
            throw new ProductPersistenceException("Failed to delete product with id " + product.getId().toString(), e);
        }
    }

    @Override
    public void deleteAll(List<Product> products, Clock clock) {
        List<UUID> productsIds = products.stream().map(p -> p.getId().value()).toList();
        try {
            List<JpaProductEntity> entities = jpaProductRepository.findAllById(productsIds);
            if (entities.size() != productsIds.size()) {
                throw new ProductConcurrentlyModifiedException(
                        "One or more products with ids " + productsIds + " were modified or deleted by someone else in the meantime. Please retry.");
            }
            log.error("One or more products with ids {} were modified or deleted by someone else in the meantime", productsIds);
            entities.forEach(entity -> entity.delete(clock.instant()));
            jpaProductRepository.saveAllAndFlush(entities);
        } catch (ObjectOptimisticLockingFailureException e) {
            log.error("One or more products with ids {} were modified or deleted by someone else in the meantime", productsIds, e);
            throw new ProductConcurrentlyModifiedException(
                    "One or more products with ids " + productsIds + " were modified or deleted by someone else in the meantime. Please retry.", e);
        } catch (DataAccessException e){
            log.error("Failed to delete products with ids {}", productsIds, e);
            throw new ProductPersistenceException("Failed to delete products with ids " + productsIds, e);
        }
    }

    @Override
    public Optional<Product> findById(ProductId id) {
        try {
        Optional<JpaProductEntity> jpaEntity = jpaProductRepository.findById(id.value());
        return jpaEntity.map(mapper::toDomain);
        } catch (DataAccessException e){
            log.error("Failed to retrieve product data with id {}", id, e);
            throw new ProductPersistenceException("Failed to retrieve product data with id " + id, e);
        }
    }

    @Override
    public List<Product> findAllById(List<ProductId> ids) {
        List<UUID> productIds = ids.stream().map(ProductId::value).toList();
        try {
        List<JpaProductEntity> jpaEntities = jpaProductRepository.findAllById(productIds);
        if (jpaEntities.isEmpty()){
            return List.of();
        }
        return jpaEntities.stream().map(mapper::toDomain).toList();
        } catch (DataAccessException e){
            String stringIds = ids.stream().map(ProductId::toString).collect(Collectors.joining(", "));
            log.error("Failed to retrieve data of the products with id {}", stringIds, e);
            throw new ProductPersistenceException("Failed to retrieve data of the products with id " + stringIds, e);
        }
    }
}
