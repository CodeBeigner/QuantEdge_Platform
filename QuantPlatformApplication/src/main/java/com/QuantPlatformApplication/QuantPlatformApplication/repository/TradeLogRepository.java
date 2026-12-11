package com.QuantPlatformApplication.QuantPlatformApplication.repository;

import org.springframework.data.jpa.repository.Query;
import com.QuantPlatformApplication.QuantPlatformApplication.model.entity.TradeLog;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface TradeLogRepository extends JpaRepository<TradeLog, Long> {
    @Query(value = "SELECT allow_entries FROM paper_entry_control WHERE id = 1 FOR UPDATE", nativeQuery = true)
    boolean lockPaperEntryPermission();

    @Query(value = "SELECT allow_entries FROM paper_entry_control WHERE id = 1", nativeQuery = true)
    boolean paperEntriesAllowed();

    boolean existsByUserIdAndSymbolAndStatus(Long userId, String symbol, String status);
    boolean existsByUserIdAndStrategyNameAndClosedAtAfter(Long userId, String strategy, java.time.Instant cutoff);
    Optional<TradeLog> findByTradeId(String tradeId);
    List<TradeLog> findByUserIdAndStatusOrderByCreatedAtDesc(Long userId, String status);
    List<TradeLog> findByUserIdOrderByCreatedAtDesc(Long userId);
    List<TradeLog> findByUserIdAndSymbolAndStatus(Long userId, String symbol, String status);
}
