package com.watersim.dto;

import com.watersim.simulation.SimulationConstants;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

// 물탱크 등록(나중에 수정도) 화면에서 입력한 값을 담는 DTO
// 숫자 항목은 int 가 아니라 Integer 로 쓴다. 비어 있을 때 null 이 되어야 @NotNull 로 검사할 수 있기 때문이다
@Getter
@Setter
public class WaterTankFormDTO {

    @NotBlank(message = "물탱크 이름을 입력하세요.")
    @Size(max = 50, message = "이름은 50자 이하로 입력하세요.")
    private String name;

    // @NotNull : 비어 있으면 안 된다 / @Min : 최솟값
    // 용량 범위는 SimulationConstants 에 한 곳에만 적어 두고 여기서 가져다 쓴다
    // (이 범위에서 ON/OFF 한 주기가 약 45초~7분이라 시뮬레이션을 눈으로 보기 좋다)
    // @Max : 최댓값
    @NotNull(message = "용량을 입력하세요.")
    @Min(value = SimulationConstants.MIN_TANK_CAPACITY,
            message = "용량은 " + SimulationConstants.MIN_TANK_CAPACITY + "L 이상 "
                    + SimulationConstants.MAX_TANK_CAPACITY + "L 이하로 입력하세요.")
    @Max(value = SimulationConstants.MAX_TANK_CAPACITY,
            message = "용량은 " + SimulationConstants.MIN_TANK_CAPACITY + "L 이상 "
                    + SimulationConstants.MAX_TANK_CAPACITY + "L 이하로 입력하세요.")
    private Integer capacity;

    @NotNull(message = "초기 수위를 입력하세요.")
    @Min(value = 0, message = "초기 수위는 0L 이상이어야 합니다.")
    private Integer initialLevel;

    @NotNull(message = "목표 수위를 입력하세요.")
    @Min(value = 0, message = "목표 수위는 0L 이상이어야 합니다.")
    private Integer targetLevel;
}