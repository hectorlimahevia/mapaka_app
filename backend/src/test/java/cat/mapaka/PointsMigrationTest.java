package cat.mapaka;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** V21 sobre una base V20 amb dades: el que ja existeix ha de continuar funcionant després. */
class PointsMigrationTest {

    @Test
    void v21_convertsExistingTasksWithoutLosingAssignmentsNorHistory() throws Exception {
        try (EmbeddedPostgres pg = EmbeddedPostgres.start()) {
            Flyway.configure().dataSource(pg.getPostgresDatabase()).target("20").load().migrate();
            JdbcTemplate db = new JdbcTemplate(pg.getPostgresDatabase());

            UUID family = db.queryForObject("""
                    INSERT INTO families (name, family_code) VALUES ('Fam', 'ABC12345') RETURNING id""", UUID.class);
            UUID parent = insertUser(db, family, "PARENT", "parent");
            UUID ana = insertChild(db, family, "Ana", true);
            UUID biel = insertChild(db, family, "Biel", true);
            UUID gone = insertChild(db, family, "Inactiu", false);
            UUID openExtra = insertTask(db, family, parent, "EXTRA");
            UUID ownExtra = insertTask(db, family, parent, "EXTRA");
            UUID bed = insertTask(db, family, parent, "RESPONSIBILITY");
            assign(db, openExtra, ana, false); // va deixar de ser individual: la fila hi és, inactiva
            assign(db, ownExtra, ana, true);
            assign(db, bed, biel, true);
            db.update("INSERT INTO task_rewards (task_id, money_amount) VALUES (?, 2)", bed);
            UUID approved = insertCompletion(db, bed, biel, "APPROVED");
            UUID pending = insertCompletion(db, bed, biel, "PENDING");

            Flyway.configure().dataSource(pg.getPostgresDatabase()).load().migrate();

            assertThat(db.queryForList("SELECT DISTINCT points FROM tasks", Integer.class)).containsExactly(10);
            assertThat(db.queryForList("SELECT DISTINCT penalty_points FROM tasks", Integer.class)).containsExactly(0);
            assertThat(activeChildren(db, openExtra)).containsExactlyInAnyOrder(ana, biel).doesNotContain(gone);
            assertThat(activeChildren(db, ownExtra)).containsExactly(ana);
            assertThat(activeChildren(db, bed)).containsExactly(biel);
            assertThat(rewardPoints(db, approved)).isZero();
            assertThat(rewardPoints(db, pending)).isEqualTo(10);
            assertThat(db.queryForObject("SELECT reward_money FROM task_completions WHERE id = ?",
                    java.math.BigDecimal.class, approved)).isEqualByComparingTo("2.00");
        }
    }

    private UUID insertUser(JdbcTemplate db, UUID family, String role, String username) {
        return db.queryForObject("""
                INSERT INTO users (family_id, username, password_hash, role) VALUES (?, ?, 'x', ?::user_role) RETURNING id""",
                UUID.class, family, username, role);
    }

    private UUID insertChild(JdbcTemplate db, UUID family, String name, boolean active) {
        UUID user = insertUser(db, family, "CHILD", name.toLowerCase());
        return db.queryForObject("""
                INSERT INTO child_profiles (user_id, display_name, birth_date, active) VALUES (?, ?, '2016-01-01', ?) RETURNING id""",
                UUID.class, user, name, active);
    }

    private UUID insertTask(JdbcTemplate db, UUID family, UUID parent, String type) {
        return db.queryForObject("""
                INSERT INTO tasks (family_id, name, task_type, created_by) VALUES (?, 'T', ?::task_type, ?) RETURNING id""",
                UUID.class, family, type, parent);
    }

    private void assign(JdbcTemplate db, UUID task, UUID child, boolean active) {
        db.update("INSERT INTO task_assignments (task_id, child_id, active) VALUES (?, ?, ?)", task, child, active);
    }

    private UUID insertCompletion(JdbcTemplate db, UUID task, UUID child, String status) {
        return db.queryForObject("""
                INSERT INTO task_completions (task_id, child_id, status, reward_money)
                VALUES (?, ?, ?::task_completion_status, 2) RETURNING id""", UUID.class, task, child, status);
    }

    private java.util.List<UUID> activeChildren(JdbcTemplate db, UUID task) {
        return db.queryForList("SELECT child_id FROM task_assignments WHERE task_id = ? AND active", UUID.class, task);
    }

    private int rewardPoints(JdbcTemplate db, UUID completion) {
        return db.queryForObject("SELECT reward_points FROM task_completions WHERE id = ?", Integer.class, completion);
    }
}
