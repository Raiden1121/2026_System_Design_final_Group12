package edu.ncu.systemdesign.carbon;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

@Repository
public class SqliteEmissionFactors implements EmissionFactors {
    private final Path database;

    public SqliteEmissionFactors(@Value("${app.carbon.factors-db:./data/emission_factors.db}") String file) {
        this.database = Path.of(file).toAbsolutePath().normalize();
    }

    @Override
    public List<EmissionCategory> categories() {
        List<EmissionCategory> found = new ArrayList<>();
        try (Connection connection = connect();
                var statement = connection.createStatement();
                ResultSet rows = statement.executeQuery("select cc_id, name, level1, level2 from categories")) {
            while (rows.next()) {
                found.add(new EmissionCategory(rows.getInt(1), rows.getString(2), rows.getString(3),
                        rows.getString(4)));
            }
            return found;
        } catch (SQLException error) {
            throw new IllegalStateException("Unable to read carbon categories from " + database, error);
        }
    }

    @Override
    public Double coefficient(int ccId) {
        try (Connection connection = connect();
                var statement = connection.prepareStatement(
                        "select value_numeric from coefficients where cc_id = ? limit 1")) {
            statement.setInt(1, ccId);
            try (ResultSet row = statement.executeQuery()) {
                if (!row.next()) return null;
                double value = row.getDouble(1);
                return row.wasNull() ? null : value;
            }
        } catch (SQLException error) {
            throw new IllegalStateException("Unable to read carbon coefficient from " + database, error);
        }
    }

    private Connection connect() throws SQLException {
        if (!Files.isRegularFile(database)) {
            throw new IllegalStateException("Carbon factors database is missing: " + database);
        }
        return DriverManager.getConnection("jdbc:sqlite:" + database.toUri() + "?mode=ro");
    }
}
