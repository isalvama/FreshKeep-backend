package com.isalvama.fresh_keep.modules.admin.infrastructure.persistence.jpa.admin;

import com.isalvama.fresh_keep.modules.admin.application.port.out.AdminRepositoryPort;
import com.isalvama.fresh_keep.modules.admin.domain.model.Admin;
import com.isalvama.fresh_keep.modules.admin.infrastructure.exception.AdminPersistenceException;
import com.isalvama.fresh_keep.modules.admin.infrastructure.persistence.jpa.admin.mapper.AdminMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
@Slf4j
public class JpaAdminRepositoryAdapter implements AdminRepositoryPort {
    private final JpaAdminSpringDataRepository jpaAdminSpringDataRepository;
    private final AdminMapper adminMapper;

    @Override
    public Optional<Admin> findByEmail(String email) {
        try{
            return jpaAdminSpringDataRepository.findByEmail(email).map(adminMapper::toDomain);
        } catch (DataAccessException e) {
            log.error("Failed to retrieve admin data with email {}", email, e);
            throw new AdminPersistenceException(
                    "Failed to retrieve admin data with email " + email, e);
        }
    }

    @Override
    public Optional<Admin> findByAccountId(UUID accountId) {
        try {
            return jpaAdminSpringDataRepository.findByAccountId(accountId).map(adminMapper::toDomain);
        } catch (DataAccessException e) {
            log.error("Failed to retrieve admin data with id {}", accountId.toString(), e);
            throw new AdminPersistenceException(
                    "Failed to retrieve admin data with id " + accountId, e);
        }
    }

    @Override
    public void save(Admin admin) {
        try {
            jpaAdminSpringDataRepository.save(adminMapper.toEntity(admin));
        } catch (DataAccessException e) {
            log.error("Failed to persist admin with id {}", admin.getId().toString(), e);
            throw new AdminPersistenceException(
                    "Failed to persist admin with id " + admin.getId().toString(), e);
        }
    }
}
