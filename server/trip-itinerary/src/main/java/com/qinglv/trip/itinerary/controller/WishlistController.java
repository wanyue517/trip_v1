package com.qinglv.trip.itinerary.controller;

import com.qinglv.trip.common.api.R;
import com.qinglv.trip.common.security.SecurityContextHelper;
import com.qinglv.trip.itinerary.service.WishlistService;
import com.qinglv.trip.itinerary.vo.CityGuideVO;
import com.qinglv.trip.itinerary.vo.NearbyRescueSpotVO;
import com.qinglv.trip.itinerary.vo.WishlistItemVO;
import com.qinglv.trip.itinerary.vo.WishlistParseResultVO;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class WishlistController {

    private final WishlistService wishlistService;

    @PostMapping("/wishlist/parse-text")
    public R<WishlistParseResultVO> parseText(@RequestBody ParseTextRequest request) {
        Long tripId = parseLongOrNull(request.getActiveTripId());
        return R.ok(wishlistService.parseText(
                SecurityContextHelper.requireCurrentUserId(),
                request.getRawText(),
                request.getHintCity(),
                tripId));
    }

    @PostMapping("/wishlist/batch-save")
    public R<List<WishlistItemVO>> batchSave(@RequestBody BatchSaveRequest request) {
        List<WishlistService.SaveSpotInput> inputs = request.getSpots() == null ? List.of()
                : request.getSpots().stream().map(s -> new WishlistService.SaveSpotInput(
                        s.getTitle(), s.getCityName(), s.getCategory(), s.getAddress(),
                        s.getLatitude(), s.getLongitude(), s.getNote(), s.getMatchedKbPoiId()
                )).toList();
        return R.ok(wishlistService.batchSave(
                SecurityContextHelper.requireCurrentUserId(),
                inputs,
                request.getSourcePlatform(),
                parseLongOrNull(request.getImportTripId()),
                request.getImportNodeKey()));
    }

    @GetMapping("/wishlist")
    public R<List<WishlistItemVO>> listMine(@RequestParam(value = "cityName", required = false) String cityName) {
        return R.ok(wishlistService.listMine(SecurityContextHelper.requireCurrentUserId(), cityName));
    }

    @DeleteMapping("/wishlist/{id}")
    public R<Void> deleteItem(@PathVariable("id") Long id) {
        wishlistService.deleteItem(SecurityContextHelper.requireCurrentUserId(), id);
        return R.ok(null);
    }

    @PostMapping("/trips/{tripId}/cities/{nodeKey}/import-wishlist")
    public R<CityGuideVO> importWishlistToCity(
            @PathVariable("tripId") Long tripId,
            @PathVariable("nodeKey") String nodeKey,
            @RequestBody ImportWishlistRequest request) {
        List<Long> ids = request.getWishlistIds() == null ? List.of()
                : request.getWishlistIds().stream().map(Long::parseLong).toList();
        return R.ok(wishlistService.importWishlistToCity(
                SecurityContextHelper.requireCurrentUserId(), tripId, nodeKey, ids));
    }

    @GetMapping("/trips/{tripId}/cities/{nodeKey}/nearby-rescue")
    public R<List<NearbyRescueSpotVO>> nearbyRescue(
            @PathVariable("tripId") Long tripId,
            @PathVariable("nodeKey") String nodeKey,
            @RequestParam(value = "lat", required = false) Double lat,
            @RequestParam(value = "lng", required = false) Double lng,
            @RequestParam(value = "mode", defaultValue = "FOOD") String mode) {
        return R.ok(wishlistService.findNearbyRescue(
                SecurityContextHelper.requireCurrentUserId(), tripId, nodeKey, lat, lng, mode));
    }

    private Long parseLongOrNull(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    @Data
    public static class ParseTextRequest {
        private String rawText;
        private String hintCity;
        private String activeTripId;
    }

    @Data
    public static class BatchSaveRequest {
        private List<SpotPayload> spots;
        private String sourcePlatform;
        private String importTripId;
        private String importNodeKey;
    }

    @Data
    public static class SpotPayload {
        private String title;
        private String cityName;
        private String category;
        private String address;
        private Double latitude;
        private Double longitude;
        private String note;
        private Long matchedKbPoiId;
    }

    @Data
    public static class ImportWishlistRequest {
        private List<String> wishlistIds;
    }
}
