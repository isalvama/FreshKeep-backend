package com.isalvama.fresh_keep.modules.account.infrastructure.persistence.jpa;

import com.isalvama.fresh_keep.modules.account.application.port.out.AccountRepositoryPort;
import com.isalvama.fresh_keep.modules.account.domain.model.Account;
import com.isalvama.fresh_keep.modules.account.domain.value_object.AccountId;
import com.isalvama.fresh_keep.modules.account.infrastructure.exception.AccountPersistenceException;
import com.isalvama.fresh_keep.modules.account.infrastructure.persistence.jpa.entity.JpaAccountEntity;
import com.isalvama.fresh_keep.modules.account.infrastructure.persistence.jpa.mapper.AccountMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
@Slf4j
public class JpaAccountRepositoryAdapter implements AccountRepositoryPort {
    private final AccountSpringDataRepository accountSpringDataRepository;
    private final AccountMapper accountMapper;

    @Override
    public Optional<Account> findByEmail(String email) {
        try {
        return accountSpringDataRepository.findByEmail(email).map(accountMapper::toDomain);
        } catch (DataAccessException e) {
            log.error("Failed to retrieve account data with email {}", email, e);
            throw new AccountPersistenceException(
                    "Failed to retrieve account data with email " + email, e);
        }
    }

    @Override
    public Account save(Account account) {
        try {
            JpaAccountEntity savedEntity = accountSpringDataRepository.findById(account.getId().value())
                    .map(entity -> {
                        entity.update(
                                account.getEmail().value(),
                                account.getPasswordHash(),
                                account.getRoles()
                        );
                        accountSpringDataRepository.save(entity);
                        return entity;
                    })
                    .orElseGet(() -> accountSpringDataRepository.save(accountMapper.toEntity(account)));
            return accountMapper.toDomain(savedEntity);
        } catch (DataAccessException e) {
            log.error("Failed to persist account data with id {}", account.getId().toString(), e);
            throw new AccountPersistenceException(
                    "Failed to persist account data with id " + account.getId().toString(), e);
        }
    }

    @Override
    public void updateLastLogIn(AccountId id, Instant now) {
        try {
            accountSpringDataRepository.updateLastLogIn(id.value(), now);
        } catch (DataAccessException e) {
            log.error("Failed to update login data of the account with id {}", id, e);
            throw new AccountPersistenceException(
                    "Failed to update login data of the account with id " + id, e);
        }
    }
}
