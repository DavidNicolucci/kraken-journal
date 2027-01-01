package dev.kraken.journal.kraken.dto;

import java.util.Map;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Le tariffe del conto al livello di oggi, per coppia e in percentuale.
 * "fees" e' la tariffa taker (a mercato), "fees_maker" quella degli ordini limite.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record TradeVolumeResult(Map<String, Tariffa> fees, @JsonProperty("fees_maker") Map<String, Tariffa> feesMaker) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Tariffa(double fee) {
    }
}
