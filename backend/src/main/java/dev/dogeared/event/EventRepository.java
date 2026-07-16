package dev.dogeared.event;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface EventRepository extends JpaRepository<Event, String> {

    /**
     * Atomically claim one prize: increment {@code claimed_prizes} in a single UPDATE, but only
     * while the event is not exhausted. Returns the number of rows changed — 0 means exhausted (or
     * the event is gone). This replaces the old {@code synchronized} read-modify-write and is
     * correct even across multiple instances.
     *
     * <p>{@code coalesce} guards a null count (an event that never had one set): it is treated as 0.
     */
    // flush/clear so the bulk UPDATE both sees pending inserts and invalidates the L1 cache — a
    // find() right after (as claimPrize does) then reloads the new count instead of a stale entity.
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
        update Event e
           set e.claimedPrizes = coalesce(e.claimedPrizes, 0) + 1
         where e.name = :name
           and (e.maxPrizes is null or coalesce(e.claimedPrizes, 0) < e.maxPrizes)
        """)
    int incrementClaimed(@Param("name") String name);
}
