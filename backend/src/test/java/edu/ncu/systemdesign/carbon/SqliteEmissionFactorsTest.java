package edu.ncu.systemdesign.carbon;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class SqliteEmissionFactorsTest {
    @Test
    void readsCopiedFactorsDatabaseWithoutChangingIt() {
        Path database = Path.of("data/emission_factors.db");
        SqliteEmissionFactors factors = new SqliteEmissionFactors(database.toString());
        assertThat(factors.categories()).hasSize(417)
                .extracting(EmissionCategory::ccId).contains(159);
        assertThat(factors.coefficient(159)).isEqualTo(0.5313);
        assertThat(factors.coefficient(-1)).isNull();
    }
}
