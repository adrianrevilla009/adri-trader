package com.adrianrevilla.trading.app.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.adrianrevilla.trading.core.domain.AssetType;
import com.adrianrevilla.trading.core.domain.Instrument;
import com.adrianrevilla.trading.core.domain.Isin;
import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import org.junit.jupiter.api.Test;

class CatalogConfigTest {
    @Test
    void theRecommendedUniverseIsWellFormedAndHasNoDuplicates() {
        List<Instrument> all = CatalogConfig.recommended();

        assertThat(all).hasSizeGreaterThan(20);
        assertThat(all).extracting(Instrument::isin).doesNotHaveDuplicates();
        assertThat(all.stream().map(Instrument::brokerId).filter(java.util.Objects::nonNull).toList())
                .doesNotHaveDuplicates();
        assertThat(all).allSatisfy(i -> {
            assertThat(i.hasDataTicker()).as(i.isin().value()).isTrue(); // needs data to be backtested
            assertThat(i.active()).isTrue();
        });
        assertThat(new HashSet<>(all.stream().map(Instrument::type).toList()))
                .containsExactlyInAnyOrder(AssetType.ETF, AssetType.STOCK);
        assertThat(all).extracting(Instrument::currency).contains("EUR", "USD");
        // eToro ids checked on the demo on 2026-12-03 (21 of 25); EUNK, SXRV, QDVG and QDVF do not exist on eToro
        var withId = all.stream().filter(i -> i.brokerId() != null).map(i -> i.isin().value()).toList();
        assertThat(withId).hasSize(21).contains("IE00B4L5Y983", "IE00B5BMR087", "IE00BKM4GZ66", "US0378331005", "NL0010273215");
        assertThat(withId).doesNotContain("IE00B4K48X80", "IE00B53SZB19", "IE00B43HR379", "IE00B42NKQ00");
    }

    @Test
    void parsesALineAndSkipsCommentsAndBlankLines() {
        var parsed = CatalogConfig.parse(List.of("# comment", "", "US67066G1040;US;USD;STOCK;NVIDIA;Chips;NVDA;1137",
                "IE00B4K48X80;XETRA;EUR;ETF;MSCI Europe;;EUNK.DE;"));

        assertThat(parsed).containsExactly(
                new Instrument(new Isin("US67066G1040"), "US", "USD", AssetType.STOCK, "NVIDIA", "Chips", "NVDA", 1137L,
                        true),
                new Instrument(new Isin("IE00B4K48X80"), "XETRA", "EUR", AssetType.ETF, "MSCI Europe", "", "EUNK.DE",
                        null, true));
    }

    @Test
    void aMalformedLineStopsTheStart() {
        assertThatThrownBy(() -> CatalogConfig.parse(List.of("US67066G1040;US;USD;STOCK;NVIDIA")))
                .hasMessageContaining("8 fields");
        assertThatThrownBy(() -> CatalogConfig.parse(List.of("US67066G1040;US;USD;BOND;NVIDIA;;NVDA;")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> CatalogConfig.parse(List.of("US67066G1040;US;USD;STOCK;NVIDIA;;NVDA;abc")))
                .isInstanceOf(NumberFormatException.class);
    }

    @Test
    void theOldEnvironmentVariablesBecomeEurEtfsOnXetra() {
        var ingestion = new IngestionProperties(false, "yahoo", "", "u",
                List.of("IE00B4L5Y983=EUNL.DE", "IE00B5BMR087=SXR8.DE", " "), 2010, false,
                List.of("IE00B4L5Y983", "IE00B4K48X80"));
        var etoro = new EtoroProperties("u", "", "", com.adrianrevilla.trading.adapter.out.brokeretoro.EToroConfig.Mode.DEMO,
                60, 20, BigDecimal.TEN, BigDecimal.TEN, true, List.of("IE00B4L5Y983=15348", "IE00B5BMR087=3275"));

        List<Instrument> out = CatalogConfig.fromEnvironment(ingestion, etoro);

        assertThat(out).extracting(i -> i.isin().value()).containsExactlyInAnyOrder("IE00B4L5Y983", "IE00B4K48X80",
                "IE00B5BMR087");
        assertThat(out).allSatisfy(i -> {
            assertThat(i.exchange()).isEqualTo("XETRA");
            assertThat(i.currency()).isEqualTo("EUR");
            assertThat(i.type()).isEqualTo(AssetType.ETF);
        });
        var eunl = out.stream().filter(i -> i.isin().value().equals("IE00B4L5Y983")).findFirst().orElseThrow();
        assertThat(eunl.dataTicker()).isEqualTo("EUNL.DE");
        assertThat(eunl.brokerId()).isEqualTo(15348L);
        var eunk = out.stream().filter(i -> i.isin().value().equals("IE00B4K48X80")).findFirst().orElseThrow();
        assertThat(eunk.dataTicker()).isEmpty();
        assertThat(eunk.name()).isEqualTo("IE00B4K48X80");
        assertThat(eunk.brokerId()).isNull();
        assertThatThrownBy(() -> CatalogConfig.fromEnvironment(new IngestionProperties(false, "yahoo", "", "u",
                List.of("IE00B4L5Y983"), 2010, false, List.of()), etoro)).hasMessageContaining("ISIN=ticker");
    }
}
