package dev.dogeared.service;

import dev.dogeared.model.ClaimRecord;
import dev.dogeared.model.Completion;
import dev.dogeared.model.KeyStorePrefix;
import dev.dogeared.model.PrizeFunnel;
import dev.dogeared.model.TranscriptStats;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Builds the solved -> proof -> gift-card funnel for an event.
 *
 * <p>Redis is the only place the GitHub/GitLab identity lives: the claim record keeps the proof URL
 * and the permanent {@code complete:} record is keyed by provider and username. The
 * transcript table has no SCM identity, so it only supplies the "solved" count.
 */
@Service
public class PrizeFunnelService {

    private static final Logger log = LoggerFactory.getLogger(PrizeFunnelService.class);
    static final String FINAL_WIN = "FINAL_WIN";
    static final String UNKNOWN_PROVIDER = "unknown";

    private final RedisJsonService redisJsonService;
    private final TranscriptService transcriptService;

    public PrizeFunnelService(RedisJsonService redisJsonService, TranscriptService transcriptService) {
        this.redisJsonService = redisJsonService;
        this.transcriptService = transcriptService;
    }

    public PrizeFunnel funnelFor(String eventName) {
        List<PrizeFunnel.Player> players = new ArrayList<>();
        for (String key : redisJsonService.keys(KeyStorePrefix.CLAIM + ":" + eventName + ":*")) {
            ClaimRecord claim = readClaim(key);
            // Zero-prize events write claim rows with no verifyUrl purely for the leaderboard.
            if (claim != null && claim.getVerifyUrl() != null) {
                players.add(toPlayer(eventName, claim));
            }
        }
        players.sort(Comparator.comparing(PrizeFunnel.Player::proofAt, Comparator.nullsLast(Comparator.naturalOrder())));

        int ordered = (int) players.stream().filter(PrizeFunnel.Player::ordered).count();
        return new PrizeFunnel(eventName, solvedCount(eventName), players.size(), ordered, players);
    }

    private ClaimRecord readClaim(String key) {
        try {
            return redisJsonService.get(key, ClaimRecord.class);
        } catch (RuntimeException e) {
            log.warn("Skipping unreadable claim record {}", key, e);
            return null;
        }
    }

    private Integer solvedCount(String eventName) {
        if (!transcriptService.isEnabled()) {
            return null;
        }
        TranscriptStats stats = transcriptService.statsForEvent(eventName);
        return stats == null ? null : stats.getOutcomeCounts().getOrDefault(FINAL_WIN, 0);
    }

    private PrizeFunnel.Player toPlayer(String eventName, ClaimRecord claim) {
        String provider = UNKNOWN_PROVIDER;
        String username = null;
        Completion.PrizeInfo prize = null;
        try {
            SCMUserValidation.SupportedSCM scm = SCMUserValidation.determineSCMProvider(claim.getVerifyUrl());
            SCMUserValidation validator = SCMUserValidation.instances.get(scm);
            if (validator != null) {
                provider = scm.name();
                username = validator.extractUsernameFromUrl(claim.getVerifyUrl());
                prize = readPrize(eventName, scm, username);
            }
        } catch (IllegalArgumentException e) {
            log.warn("Can't derive SCM identity from claim {}: {}", claim.getClaimId(), e.getMessage());
        }
        return new PrizeFunnel.Player(
            provider, username, claim.getClaimId(), claim.getTimestamp(), claim.getCurrency(),
            prize == null ? null : prize.getOrderId(),
            prize == null ? null : prize.getPoNumber());
    }

    private Completion.PrizeInfo readPrize(String eventName, SCMUserValidation.SupportedSCM scm, String username) {
        String key = EventUtils.getCompletionKey(KeyStorePrefix.COMPLETE.toString(), eventName, scm.name(), username);
        Completion completion = redisJsonService.get(key, Completion.class);
        return completion == null ? null : completion.getPrizeInfo();
    }
}
