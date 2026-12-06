package net.azisaba.taxoffice.manager;

import net.azisaba.taxoffice.DBConnector;
import org.jetbrains.annotations.NotNull;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;
import java.util.function.LongUnaryOperator;

public class PointsManager {
    private final String table;
    private final boolean vote;

    public PointsManager() {
        this(false);
    }

    public PointsManager(boolean vote) {
        this.vote = vote;
        this.table = vote ? "`vote_players`" : "`players`";
    }

    /**
     * Gets the current points of the player.
     * @param uuid The UUID of the player.
     * @return The current points of the player.
     */
    public long getPoints(@NotNull UUID uuid) {
        try {
            return DBConnector.getPrepareStatement("SELECT `points` FROM " + table + " WHERE `uuid` = ?", ps -> {
                ps.setString(1, uuid.toString());
                ResultSet rs = ps.executeQuery();
                if (!rs.next()) {
                    return 0L;
                }
                return rs.getLong("points");
            });
        } catch (SQLException e) {
            throw new RuntimeException(e);
        }
    }

    /**
     * Give the points to the player.
     * @param uuid The UUID of the player.
     * @param points The points to add.
     * @return points before the addition.
     */
    public long givePoints(@NotNull UUID uuid, long points) {
        if (vote) {
            return updateVotePoints(uuid, old -> Math.addExact(old, points));
        }
        try {
            return DBConnector.getPrepareStatement("INSERT INTO " + table + " (`uuid`, `name`, `points`) VALUES(?, ?, ?) ON DUPLICATE KEY UPDATE `points` = `points` + VALUES(`points`)", ps -> {
                ps.setString(1, uuid.toString());
                ps.setString(2, uuid.toString());
                ps.setLong(3, points);
                long old = getPoints(uuid);
                ps.executeUpdate();
                return old;
            });
        } catch (SQLException e) {
            throw new RuntimeException(e);
        }
    }

    /**
     * Take the points from the player.
     * @param uuid The UUID of the player.
     * @param points The points to remove.
     * @return points before the removal.
     */
    public long takePoints(@NotNull UUID uuid, long points) {
        if (vote) {
            return updateVotePoints(uuid, old -> Math.subtractExact(old, points));
        }
        try {
            return DBConnector.getPrepareStatement("INSERT INTO " + table + " (`uuid`, `name`, `points`) VALUES(?, ?, ?) ON DUPLICATE KEY UPDATE `points` = `points` - VALUES(`points`)", ps -> {
                ps.setString(1, uuid.toString());
                ps.setString(2, uuid.toString());
                ps.setLong(3, points);
                long old = getPoints(uuid);
                ps.executeUpdate();
                return old;
            });
        } catch (SQLException e) {
            throw new RuntimeException(e);
        }
    }

    /**
     * Sets the points of the player.
     * @param uuid The UUID of the player.
     * @param points The points to set.
     * @return old points.
     */
    public long setPoints(@NotNull UUID uuid, long points) {
        if (vote) {
            return updateVotePoints(uuid, old -> points);
        }
        try {
            return DBConnector.getPrepareStatement("INSERT INTO " + table + " (`uuid`, `name`, `points`) VALUES(?, ?, ?) ON DUPLICATE KEY UPDATE `points` = VALUES(`points`)", ps -> {
                ps.setString(1, uuid.toString());
                ps.setString(2, uuid.toString());
                ps.setLong(3, points);
                long old = getPoints(uuid);
                ps.executeUpdate();
                return old;
            });
        } catch (SQLException e) {
            throw new RuntimeException(e);
        }
    }

    private long updateVotePoints(UUID uuid, LongUnaryOperator update) {
        String key = uuid.toString();
        try {
            return DBConnector.use(connection -> {
                connection.setAutoCommit(false);
                try {
                    // The upsert locks this player's row until the transaction finishes.
                    try (PreparedStatement insert = connection.prepareStatement(
                            "INSERT INTO `vote_players` (`uuid`, `name`) VALUES (?, ?) ON DUPLICATE KEY UPDATE `uuid` = `uuid`")) {
                        insert.setString(1, key);
                        insert.setString(2, key);
                        insert.executeUpdate();
                    }
                    long old;
                    try (PreparedStatement select = connection.prepareStatement(
                            "SELECT `points` FROM `vote_players` WHERE `uuid` = ? FOR UPDATE")) {
                        select.setString(1, key);
                        try (ResultSet rows = select.executeQuery()) {
                            rows.next();
                            old = rows.getLong("points");
                        }
                    }
                    try (PreparedStatement write = connection.prepareStatement(
                            "UPDATE `vote_players` SET `points` = ? WHERE `uuid` = ?")) {
                        write.setLong(1, update.applyAsLong(old));
                        write.setString(2, key);
                        write.executeUpdate();
                    }
                    connection.commit();
                    return old;
                } catch (SQLException | RuntimeException e) {
                    try {
                        connection.rollback();
                    } catch (SQLException rollbackFailure) {
                        e.addSuppressed(rollbackFailure);
                    }
                    throw e;
                }
            });
        } catch (SQLException e) {
            throw new RuntimeException(e);
        }
    }
}
