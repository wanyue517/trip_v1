package com.qinglv.trip.collaboration.dto;

import lombok.Data;

@Data
public class CreateShareRequest {
    private String role; // VIEWER or EDITOR
}
