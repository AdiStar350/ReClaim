package com.example.reclaimbackend.config;

import com.example.reclaimbackend.model.Claim;
import com.example.reclaimbackend.model.Item;
import com.example.reclaimbackend.model.PasswordResetToken;
import com.example.reclaimbackend.model.PendingRegistration;
import com.example.reclaimbackend.model.User;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.data.mongodb.core.index.PartialIndexFilter;
import org.springframework.data.mongodb.core.query.Collation;
import org.springframework.data.mongodb.core.query.Criteria;

/**
 * Creates every index the app relies on: fast item search,
 * unique emails, and one pending claim per person per item.
 */
@Configuration
@Slf4j
@RequiredArgsConstructor
public class MongoIndexConfig {

    private final MongoTemplate mongoTemplate;

    @PostConstruct
    public void initIndexes() {
        ensure(Item.class, new Index()
                .on("category", Sort.Direction.ASC)
                .on("status", Sort.Direction.ASC)
                .on("type", Sort.Direction.ASC)
                .on("reportedAt", Sort.Direction.DESC));
        ensure(Item.class, new Index()
                .on("targetLostReportId", Sort.Direction.ASC)
                .on("status", Sort.Direction.ASC));

        // Strength 2 ignores case, so Ann@x.com and ann@x.com are one account.
        ensure(User.class, new Index()
                .on("email", Sort.Direction.ASC)
                .unique()
                .collation(Collation.of("en").strength(2)));
        ensure(PendingRegistration.class, new Index()
                .on("email", Sort.Direction.ASC)
                .unique());
        ensure(PasswordResetToken.class, new Index()
                .on("email", Sort.Direction.ASC)
                .unique());

        // Reviewed claims are left out, so a declined user can try again.
        ensure(Claim.class, new Index()
                .on("itemId", Sort.Direction.ASC)
                .on("claimantId", Sort.Direction.ASC)
                .unique()
                .partial(PartialIndexFilter.of(Criteria.where("status").is("PENDING"))));
    }

    /**
     * Creates one index. A failure is logged and does not stop the others.
     * A unique index fails if duplicates are already stored; remove them and restart.
     */
    private void ensure(Class<?> type, Index index) {
        try {
            mongoTemplate.indexOps(type).ensureIndex(index);
        } catch (Exception ex) {
            log.warn("Could not create index {} on {}: {}",
                    index.getIndexKeys(), type.getSimpleName(), ex.getMessage());
        }
    }

}
