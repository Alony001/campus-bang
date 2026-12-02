package com.campus.bang.tool;

import com.campus.bang.common.R;
import com.campus.bang.log.Log;
import com.campus.bang.tool.dto.RoomReportBo;
import com.campus.bang.tool.vo.RoomSlotVo;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** 空教室众包上报 */
@RestController
@RequestMapping("/api/tools/rooms")
@RequiredArgsConstructor
public class RoomController {

    private final RoomService roomService;

    @GetMapping
    public R<List<RoomSlotVo>> slots(@RequestParam(required = false) Short weekday,
                                     @RequestParam(required = false) String building) {
        return R.ok(roomService.slots(weekday, building));
    }

    @GetMapping("/buildings")
    public R<List<String>> buildings() {
        return R.ok(roomService.buildings());
    }

    @Log(title = "空教室上报", businessType = 1)
    @PostMapping("/report")
    public R<Void> report(@Valid @RequestBody RoomReportBo bo) {
        roomService.report(bo);
        return R.ok();
    }
}
