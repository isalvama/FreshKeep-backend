package com.isalvama.fresh_keep.modules.user.infrastructure.persistence.jpa;

import com.isalvama.fresh_keep.modules.space.infrastructure.exception.SpacePersistenceException;
import com.isalvama.fresh_keep.modules.user.application.port.out.UserRepositoryPort;
import com.isalvama.fresh_keep.modules.user.domain.model.User;
import com.isalvama.fresh_keep.modules.user.infrastructure.exception.UserPersistenceException;
import com.isalvama.fresh_keep.modules.user.infrastructure.persistence.jpa.mapper.UserMapper;
import com.isalvama.fresh_keep.modules.user.infrastructure.persistence.jpa.spring_data_repository.JpaUserSpringDataRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
@Slf4j
public class JpaUserRepositoryAdapter implements UserRepositoryPort {
    private final JpaUserSpringDataRepository jpaUserSpringDataRepository;
    private final UserMapper userMapper;

    @Override
    public Optional<User> findByEmail(String email) {
        try{
            return jpaUserSpringDataRepository.findByEmail(email).map(userMapper::toDomain);
        } catch (DataAccessException e) {
            log.error("Failed to retrieve user data with email {}", email, e);
            throw new UserPersistenceException(
                    "Failed to retrieve user data with email " + email, e);
        }
    }

    @Override
    public Optional<User> findByAccountId(UUID accountId) {
        try {
            return jpaUserSpringDataRepository.findByAccountId(accountId).map(userMapper::toDomain);
        } catch (DataAccessException e) {
            log.error("Failed to retrieve user data with id {}", accountId.toString(), e);
            throw new UserPersistenceException(
                    "Failed to retrieve user data with id " + accountId, e);
        }
    }

    @Override
    public void save(User user) {
        try {
            jpaUserSpringDataRepository.save(userMapper.toEntity(user));
        } catch (DataAccessException e) {
            log.error("Failed to persist user with id {}", user.getId().toString(), e);
            throw new UserPersistenceException(
                    "Failed to persist user with id " + user.getId(), e);
        }
    }
}
