package com.shecancode.attendence.registration.dao;

import java.util.List;
import java.util.UUID;

public record GroupResponse(UUID groupId, String name, List<TrackResponse> tracks) {

    public record TrackResponse(UUID trackId, String name) {
    }
}
