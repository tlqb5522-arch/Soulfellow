package com.tranquoc.soulfellow.survival;

// Người chơi có thanh nước và thân nhiệt (PlayerThirstMixin gắn vào Player).
public interface ThirstHolder {
    ThirstData soulfellow$thirst();

    TemperatureData soulfellow$temperature();
}
