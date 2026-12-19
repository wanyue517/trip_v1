package com.qinglv.trip.common.storage;

import java.io.IOException;

/**
 * Decoupled SPI allowing trip-planning services (e.g. AmapPoiAuditService)
 * to re-host remote third-party images into the active storage backend.
 */
public interface MediaArchiveGateway {

    String archiveImageBytes(byte[] bytes, String ext) throws IOException;
}
