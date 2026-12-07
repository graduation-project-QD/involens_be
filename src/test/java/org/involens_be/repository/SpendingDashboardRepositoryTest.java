package org.involens_be.repository;

import lombok.extern.slf4j.Slf4j;
import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.involens_be.entity.*;
import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.repository.Query;
import java.time.LocalDate;
import static org.junit.jupiter.api.Assertions.*;

@Slf4j
class SpendingDashboardRepositoryTest {
    /** Validates invoice/vendor joins and mandatory ownership restrictions against Hibernate metadata without a database. */
    @Test
    void validatesPersonalSpendingQuery() throws Exception {
        log.info("Validating personal spending HQL");
        var registry = new StandardServiceRegistryBuilder()
                .applySetting("hibernate.dialect", "org.hibernate.dialect.PostgreSQLDialect")
                .applySetting("hibernate.boot.allow_jdbc_metadata_access", false)
                .applySetting("hibernate.hbm2ddl.auto", "none").build();
        try (var factory = new MetadataSources(registry).addAnnotatedClass(InvoiceEntity.class)
                .addAnnotatedClass(DocumentEntity.class).addAnnotatedClass(VendorEntity.class)
                .buildMetadata().buildSessionFactory(); var session = factory.openSession()) {
            String hql = SpendingDashboardRepository.class.getMethod("findSpendingRows", Long.class,
                    LocalDate.class, LocalDate.class).getAnnotation(Query.class).value();
            assertTrue(hql.contains("and d.uploadedById = :userId"));
            assertFalse(hql.contains(":manager"));
            session.createQuery(hql, SpendingDashboardRepository.SpendingRow.class)
                    .setParameter("userId", 12L).setParameter("dateFrom", LocalDate.of(2025, 1, 1))
                    .setParameter("dateTo", LocalDate.of(2026, 12, 31));
        } finally {
            StandardServiceRegistryBuilder.destroy(registry);
        }
    }
}
