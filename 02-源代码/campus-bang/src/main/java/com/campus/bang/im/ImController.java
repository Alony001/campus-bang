package com.campus.bang.im;

import com.campus.bang.common.R;
import com.campus.bang.im.vo.ConversationVo;
import com.campus.bang.im.vo.MessageVo;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/conversations")
@RequiredArgsConstructor
public class ImController {

    private final ImService imService;

    /** 发起或复用会话。body：postId（可空）、targetUserId */
    @PostMapping
    public R<Long> open(@RequestBody Map<String, Object> body) {
        Long postId = body.get("postId") == null ? null : Long.valueOf(String.valueOf(body.get("postId")));
        Long targetUserId = body.get("targetUserId") == null ? null : Long.valueOf(String.valueOf(body.get("targetUserId")));
        return R.ok(imService.open(postId, targetUserId));
    }

    @GetMapping
    public R<List<ConversationVo>> list() {
        return R.ok(imService.list());
    }

    @GetMapping("/{id}/messages")
    public R<List<MessageVo>> messages(@PathVariable Long id) {
        return R.ok(imService.messages(id));
    }

    /** body：content、type（1 文本 / 2 临时联系方式）、ttlHours（类型 2 有效小时数，默认 24） */
    @PostMapping("/{id}/messages")
    public R<Long> send(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        String content = body.get("content") == null ? null : String.valueOf(body.get("content"));
        Short type = body.get("type") == null ? null : Short.valueOf(String.valueOf(body.get("type")));
        Integer ttl = body.get("ttlHours") == null ? null : Integer.valueOf(String.valueOf(body.get("ttlHours")));
        return R.ok(imService.send(id, content, type, ttl));
    }

    @PutMapping("/{id}/read")
    public R<Void> read(@PathVariable Long id) {
        imService.markRead(id);
        return R.ok();
    }
}
