package com.qinglv.trip.memory.convert;

import com.qinglv.trip.memory.domain.entity.CheckinRecord;
import com.qinglv.trip.memory.domain.entity.TravelPhoto;
import com.qinglv.trip.memory.vo.CheckinRecordVO;
import com.qinglv.trip.memory.vo.TravelPhotoVO;
import org.springframework.stereotype.Component;

@Component
public class MemoryConvert {

    public CheckinRecordVO toCheckinVO(CheckinRecord r) {
        return CheckinRecordVO.builder()
                .checkinId(String.valueOf(r.getId()))
                .tripId(r.getTripId() == null ? null : String.valueOf(r.getTripId()))
                .nodeKey(r.getNodeKey())
                .cityCode(r.getCityCode())
                .cityName(r.getCityName())
                .planItemId(r.getPlanItemId() == null ? null : String.valueOf(r.getPlanItemId()))
                .placeName(r.getPlaceName())
                .status(r.getStatus())
                .source(r.getSource())
                .dwellMinutes(r.getDwellMinutes() == null ? 0 : r.getDwellMinutes())
                .latitude(r.getLatitude())
                .longitude(r.getLongitude())
                .accuracyM(r.getAccuracyM())
                .note(r.getNote())
                .arrivedAt(r.getArrivedAt())
                .confirmedAt(r.getConfirmedAt())
                .build();
    }

    public TravelPhotoVO toPhotoVO(TravelPhoto p) {
        return TravelPhotoVO.builder()
                .photoId(String.valueOf(p.getId()))
                .tripId(String.valueOf(p.getTripId()))
                .checkinId(p.getCheckinId() == null ? null : String.valueOf(p.getCheckinId()))
                .cityName(p.getCityName())
                .fileUrl(p.getFileUrl())
                .thumbnailUrl(p.getThumbnailUrl())
                .caption(p.getCaption())
                .latitude(p.getLatitude())
                .longitude(p.getLongitude())
                .createdAt(p.getCreatedAt())
                .build();
    }
}
