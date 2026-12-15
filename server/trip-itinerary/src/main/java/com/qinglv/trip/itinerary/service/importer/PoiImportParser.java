package com.qinglv.trip.itinerary.service.importer;

import com.qinglv.trip.itinerary.dto.PoiImportRow;

import java.util.List;

/**
 * Strategy interface for parsing external POI batch datasets (JSON, EXCEL, CSV).
 */
public interface PoiImportParser {
    String format();

    List<PoiImportRow> parse(byte[] bytes);
}
