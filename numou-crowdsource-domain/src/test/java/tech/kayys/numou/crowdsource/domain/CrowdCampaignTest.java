package tech.kayys.numou.crowdsource.domain;

import static org.junit.jupiter.api.Assertions.*;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CrowdCampaignTest {
    private static final Instant CREATED = Instant.parse("2026-01-01T00:00:00Z");
    private CrowdCampaign draft() {
        return new CrowdCampaign(UUID.randomUUID(), "tenant-a", "party-owner", "Campaign", "Description",
                CREATED.plusSeconds(60), CREATED.plusSeconds(3600), CREATED, CREATED, CampaignStatus.DRAFT);
    }
    @Test void followsCampaignLifecycle() {
        CrowdCampaign published = draft().publish(CREATED.plusSeconds(1));
        assertEquals(CampaignStatus.PUBLISHED, published.status());
        CrowdCampaign paused = published.pause(CREATED.plusSeconds(2));
        assertEquals(CampaignStatus.PAUSED, paused.status());
        assertEquals(CampaignStatus.PUBLISHED, paused.resume(CREATED.plusSeconds(3)).status());
        assertEquals(CampaignStatus.CANCELLED, paused.cancel(CREATED.plusSeconds(4)).status());
    }
    @Test void rejectsInvalidTransitionsAndInvalidWindow() {
        CrowdCampaign campaign = draft();
        assertThrows(IllegalStateException.class, () -> campaign.resume(CREATED.plusSeconds(1)));
        assertThrows(IllegalArgumentException.class, () -> new CrowdCampaign(UUID.randomUUID(), "tenant-a",
                "party-owner", "Bad", "Description", CREATED, CREATED, CREATED, CREATED, CampaignStatus.DRAFT));
    }
}
