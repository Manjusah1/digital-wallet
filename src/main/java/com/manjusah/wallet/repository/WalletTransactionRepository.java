package com.manjusah.wallet.repository;

import com.manjusah.wallet.entity.WalletTransaction;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface WalletTransactionRepository extends JpaRepository<WalletTransaction, Long> {

    /** Uses the (account_id, created_at) index. The id tiebreak keeps rows in the same second in order. */
    Page<WalletTransaction> findByAccountIdOrderByCreatedAtDescIdDesc(Long accountId, Pageable pageable);

    List<WalletTransaction> findByReference(String reference);
}
