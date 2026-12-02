package ru.miet.activitycontroller.core;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

public class Database implements AutoCloseable {

    public record ServerResult(
            int id,
            String name,
            float latitude,
            float longitude,
            ServerStatus status,
            String address,
            String notes
    ) {}

    public record Tag(int id, String key, String name, boolean isSystem) {}

    // foreign_keys=on is required, SQLite ignores ON DELETE CASCADE otherwise
    private static final String url = "jdbc:sqlite:sample.db?foreign_keys=on";
    private final Connection connection;

    public Database() throws SQLException {
        connection = DriverManager.getConnection(url);
        createNewTable();
        createTagTables();
    }

    @Override
    public void close() throws SQLException {
        connection.close();
    }

    private void createNewTable() {
        String sql = "CREATE TABLE IF NOT EXISTS servers (\n"
                + " id INTEGER PRIMARY KEY,\n"
                + " name TEXT NOT NULL,\n"
                + " latitude REAL NOT NULL,\n"
                + " longitude REAL NOT NULL,\n"
                + " status TEXT NOT NULL,\n"
                + " address TEXT NOT NULL,\n"
                + " notes TEXT NOT NULL DEFAULT ''\n"
                + ");";

        try (var stmt = connection.createStatement()) {
            stmt.execute(sql);
        } catch (SQLException e) {
            System.out.println(e.getMessage());
        }
    }

    private void createTagTables() throws SQLException {
        try (var stmt = connection.createStatement()) {
            stmt.execute("""
                    CREATE TABLE IF NOT EXISTS tags (
                        id INTEGER PRIMARY KEY,
                        tag_key TEXT UNIQUE,
                        name TEXT NOT NULL UNIQUE COLLATE NOCASE,
                        is_system INTEGER NOT NULL DEFAULT 0
                    )""");
            stmt.execute("""
                    CREATE TABLE IF NOT EXISTS server_tags (
                        server_id INTEGER NOT NULL REFERENCES servers(id) ON DELETE CASCADE,
                        tag_id INTEGER NOT NULL REFERENCES tags(id) ON DELETE CASCADE,
                        PRIMARY KEY (server_id, tag_id)
                    )""");
        }

        // Make sure every system tag exists; already existing ones are left alone.
        var sql = "INSERT OR IGNORE INTO tags(tag_key, name, is_system) VALUES (?, ?, 1)";
        try (var pstmt = connection.prepareStatement(sql)) {
            for (SystemTag tag : SystemTag.values()) {
                pstmt.setString(1, tag.key());
                pstmt.setString(2, tag.displayName());
                pstmt.executeUpdate();
            }
        }
    }

    public List<ServerResult> getServers() throws SQLException {
        List<ServerResult> list = new ArrayList<>();
        var sql = "SELECT id, name, latitude, longitude, status, address, notes FROM servers";

        try (var stmt = connection.createStatement();
             var rs = stmt.executeQuery(sql)) {
            while (rs.next()) {
                list.add(new ServerResult(
                        rs.getInt("id"),
                        rs.getString("name"),
                        rs.getFloat("latitude"),
                        rs.getFloat("longitude"),
                        ServerStatus.valueOf(rs.getString("status")),
                        rs.getString("address"),
                        rs.getString("notes")
                ));
            }
        } catch (SQLException e) {
            System.err.println(e.getMessage());
        }
        return list;
    }

    public int insertServer(String name, float latitude, float longitude, ServerStatus status, String address, String notes) throws SQLException {
        String sql = """
        INSERT INTO servers(name, latitude, longitude, status, address, notes) VALUES (?, ?, ?, ?, ?, ?)
            """;

        try (var pstmt = connection.prepareStatement(sql)) {
            pstmt.setString(1, name);
            pstmt.setFloat(2, latitude);
            pstmt.setFloat(3, longitude);
            pstmt.setString(4, status.name());
            pstmt.setString(5, address);
            pstmt.setString(6, notes == null ? "" : notes);
            pstmt.executeUpdate();

            try (var generatedKeys = pstmt.getGeneratedKeys()) {
                if (generatedKeys.next()) {
                    return generatedKeys.getInt(1);
                }
            }
        }

        return -1;
    }

    public void updateServerStatus(int id, ServerStatus status) throws SQLException {
        String sql = "UPDATE servers SET status = ? WHERE id = ?";

        try (var pstmt = connection.prepareStatement(sql)) {
            pstmt.setString(1, status.name());
            pstmt.setInt(2, id);
            pstmt.executeUpdate();
        }
    }

    public void updateServerNotes(int id, String notes) throws SQLException {
        String sql = "UPDATE servers SET notes = ? WHERE id = ?";

        try (var pstmt = connection.prepareStatement(sql)) {
            pstmt.setString(1, notes == null ? "" : notes);
            pstmt.setInt(2, id);
            pstmt.executeUpdate();
        }
    }

    public ServerResult getServer(int id) throws SQLException {
        var sql = "SELECT * FROM servers WHERE id = ?;";
        try (var stmt = connection.prepareStatement(sql)) {
            stmt.setInt(1, id);
            try (var rs = stmt.executeQuery()) {
                if (rs.next()) {
                    return new ServerResult(
                            rs.getInt("id"),
                            rs.getString("name"),
                            rs.getFloat("latitude"),
                            rs.getFloat("longitude"),
                            ServerStatus.valueOf(rs.getString("status")),
                            rs.getString("address"),
                            rs.getString("notes")
                    );
                }
            }
        } catch (SQLException e) {
            System.err.println(e.getMessage());
        }
        return null;
    }

    // ---------------------------------------------------------------- tags

    private static Tag mapTag(java.sql.ResultSet rs) throws SQLException {
        return new Tag(rs.getInt("id"), rs.getString("tag_key"), rs.getString("name"), rs.getInt("is_system") == 1);
    }

    public List<Tag> getTags() throws SQLException {
        List<Tag> list = new ArrayList<>();
        try (var stmt = connection.createStatement();
             var rs = stmt.executeQuery("SELECT id, tag_key, name, is_system FROM tags ORDER BY name")) {
            while (rs.next()) {
                list.add(mapTag(rs));
            }
        }
        return list;
    }

    /** Creates a user tag and returns its id. Fails if a tag with this name already exists. */
    public int createTag(String name) throws SQLException {
        try (var pstmt = connection.prepareStatement("INSERT INTO tags(name, is_system) VALUES (?, 0)")) {
            pstmt.setString(1, name);
            pstmt.executeUpdate();
            try (var keys = pstmt.getGeneratedKeys()) {
                if (keys.next()) {
                    return keys.getInt(1);
                }
            }
        }
        return -1;
    }

    /** Renames a user tag. System tags cannot be renamed. */
    public void renameTag(int tagId, String newName) throws SQLException {
        try (var pstmt = connection.prepareStatement("UPDATE tags SET name = ? WHERE id = ? AND is_system = 0")) {
            pstmt.setString(1, newName);
            pstmt.setInt(2, tagId);
            if (pstmt.executeUpdate() == 0) {
                throw new IllegalArgumentException("Tag not found or is a system tag: " + tagId);
            }
        }
    }

    /** Deletes a user tag (its links to servers are removed by cascade). System tags cannot be deleted. */
    public void deleteTag(int tagId) throws SQLException {
        try (var pstmt = connection.prepareStatement("DELETE FROM tags WHERE id = ? AND is_system = 0")) {
            pstmt.setInt(1, tagId);
            if (pstmt.executeUpdate() == 0) {
                throw new IllegalArgumentException("Tag not found or is a system tag: " + tagId);
            }
        }
    }

    public void addTagToServer(int serverId, int tagId) throws SQLException {
        try (var pstmt = connection.prepareStatement("INSERT OR IGNORE INTO server_tags(server_id, tag_id) VALUES (?, ?)")) {
            pstmt.setInt(1, serverId);
            pstmt.setInt(2, tagId);
            pstmt.executeUpdate();
        }
    }

    public void removeTagFromServer(int serverId, int tagId) throws SQLException {
        try (var pstmt = connection.prepareStatement("DELETE FROM server_tags WHERE server_id = ? AND tag_id = ?")) {
            pstmt.setInt(1, serverId);
            pstmt.setInt(2, tagId);
            pstmt.executeUpdate();
        }
    }

    public List<Tag> getTagsForServer(int serverId) throws SQLException {
        List<Tag> list = new ArrayList<>();
        var sql = """
                SELECT t.id, t.tag_key, t.name, t.is_system
                FROM tags t JOIN server_tags st ON st.tag_id = t.id
                WHERE st.server_id = ? ORDER BY t.name""";
        try (var pstmt = connection.prepareStatement(sql)) {
            pstmt.setInt(1, serverId);
            try (var rs = pstmt.executeQuery()) {
                while (rs.next()) {
                    list.add(mapTag(rs));
                }
            }
        }
        return list;
    }

    public boolean hasTag(int serverId, SystemTag tag) throws SQLException {
        var sql = """
                SELECT 1 FROM server_tags st JOIN tags t ON t.id = st.tag_id
                WHERE st.server_id = ? AND t.tag_key = ?""";
        try (var pstmt = connection.prepareStatement(sql)) {
            pstmt.setInt(1, serverId);
            pstmt.setString(2, tag.key());
            try (var rs = pstmt.executeQuery()) {
                return rs.next();
            }
        }
    }

    public void removeServer(int id) throws SQLException {
        var sql = "DELETE FROM servers WHERE id = ?;";
        try (var stmt = connection.prepareStatement(sql)) {
            stmt.setInt(1, id);
            stmt.executeUpdate();
        }
    }
}