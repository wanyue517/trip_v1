package com.qinglv.trip.collaboration.controller;

import com.qinglv.trip.collaboration.service.TripVoteService;
import com.qinglv.trip.collaboration.vo.TripVoteSummaryVO;
import com.qinglv.trip.common.api.R;
import com.qinglv.trip.common.security.SecurityContextHelper;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class TripVoteController {

    private final TripVoteService voteService;

    @PostMapping("/trips/{tripId}/cities/{nodeKey}/vote-sessions")
    public R<TripVoteSummaryVO> createSession(
            @PathVariable("tripId") Long tripId,
            @PathVariable("nodeKey") String nodeKey) {
        return R.ok(voteService.createOrReuseSession(SecurityContextHelper.requireCurrentUserId(), tripId, nodeKey));
    }

    @GetMapping("/trips/{tripId}/cities/{nodeKey}/vote-sessions/latest")
    public R<TripVoteSummaryVO> latestSession(
            @PathVariable("tripId") Long tripId,
            @PathVariable("nodeKey") String nodeKey) {
        return R.ok(voteService.getLatestForCity(SecurityContextHelper.requireCurrentUserId(), tripId, nodeKey));
    }

    @GetMapping("/public/votes/{token}")
    public R<TripVoteSummaryVO> getPublicSummary(@PathVariable("token") String token) {
        return R.ok(voteService.getPublicSummary(token));
    }

    @PostMapping("/public/votes/{token}/submit")
    public R<TripVoteSummaryVO> submitPublicVotes(
            @PathVariable("token") String token,
            @RequestBody SubmitVoteRequest request) {
        List<TripVoteService.VoteChoiceInput> choices = request.getChoices() == null ? List.of()
                : request.getChoices().stream()
                .map(c -> new TripVoteService.VoteChoiceInput(c.getItemTitle(), c.getVote()))
                .toList();
        return R.ok(voteService.submitPublicVotes(
                token, request.getVoterNickname(), choices,
                request.getSuggestionTitle(), request.getSuggestionNote()));
    }

    @GetMapping(value = "/public/votes/{token}/page", produces = MediaType.TEXT_HTML_VALUE + ";charset=UTF-8")
    public String renderPublicVotePage(@PathVariable("token") String token) {
        TripVoteSummaryVO summary = voteService.getPublicSummary(token);
        String safeTitle = escapeHtml(summary.getTitle());
        String safeToken = escapeHtml(token);
        return """
                <!DOCTYPE html>
                <html lang="zh-CN">
                <head>
                  <meta charset="UTF-8" />
                  <meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no" />
                  <title>%s · 轻旅同伴投票</title>
                  <style>
                    body{margin:0;font-family:-apple-system,BlinkMacSystemFont,"PingFang SC",sans-serif;background:#F4F7FB;color:#111827}
                    .wrap{max-width:480px;margin:0 auto;padding:18px 16px 96px}
                    .hdr{background:linear-gradient(135deg,#0B66C3,#38BDF8);color:#fff;border-radius:20px;padding:18px;margin-bottom:14px}
                    .hdr h1{margin:0 0 6px;font-size:20px}
                    .hdr p{margin:0;font-size:13px;opacity:.9}
                    .card{background:#fff;border-radius:16px;padding:14px;margin-bottom:10px;box-shadow:0 4px 14px rgba(15,23,42,.05)}
                    .row{display:flex;align-items:center;justify-content:space-between;gap:10px}
                    .name{font-weight:700;font-size:15px}
                    .sub{font-size:12px;color:#6B7280;margin-top:3px}
                    .btns{display:flex;gap:6px}
                    .pill{border:1px solid #E5E7EB;background:#F9FAFB;color:#374151;border-radius:999px;padding:6px 12px;font-size:12px;font-weight:600;cursor:pointer}
                    .pill.up.on{background:#0B66C3;border-color:#0B66C3;color:#fff}
                    .pill.down.on{background:#EF4444;border-color:#EF4444;color:#fff}
                    input{width:100%%;box-sizing:border-box;border:1px solid #E5E7EB;border-radius:12px;padding:10px 12px;font-size:14px;margin-top:8px}
                    .bar{position:fixed;left:0;right:0;bottom:0;background:#fff;padding:12px 16px;box-shadow:0 -4px 16px rgba(15,23,42,.08)}
                    .submit{width:100%%;max-width:448px;display:block;margin:0 auto;height:44px;border:none;border-radius:999px;background:linear-gradient(135deg,#0B66C3,#2563EB);color:#fff;font-size:15px;font-weight:700;cursor:pointer}
                  </style>
                </head>
                <body>
                  <div class="wrap">
                    <div class="hdr">
                      <h1>%s</h1>
                      <p id="meta">加载中…</p>
                    </div>
                    <div class="card">
                      <div class="name">你的昵称</div>
                      <input id="nick" placeholder="输入昵称" />
                    </div>
                    <div id="list"></div>
                    <div class="card">
                      <div class="name">补充想去的地点</div>
                      <input id="sug" placeholder="例如：某家老火锅 / 小众咖啡馆" />
                    </div>
                  </div>
                  <div class="bar"><button class="submit" onclick="submitVotes()">提交投票</button></div>
                  <script>
                    const token = "%s";
                    const state = {};
                    async function load() {
                      const r = await fetch(`/api/v1/public/votes/${token}`).then(x => x.json());
                      const d = r.data;
                      document.getElementById('meta').textContent = `${d.cityName} · 已有 ${d.totalVoters} 人参与`;
                      const list = document.getElementById('list');
                      list.innerHTML = '';
                      d.items.forEach(it => {
                        const div = document.createElement('div');
                        div.className = 'card';
                        div.innerHTML = `<div class="row"><div><div class="name">${it.title}</div><div class="sub">${it.zoneTitle} · 想去 ${it.upCount} · 跳过 ${it.downCount}</div></div><div class="btns"><button class="pill up" onclick="pick('${it.title.replace(/'/g,"\\\\'")}','UP',this)">想去</button><button class="pill down" onclick="pick('${it.title.replace(/'/g,"\\\\'")}','DOWN',this)">跳过</button></div></div>`;
                        list.appendChild(div);
                      });
                    }
                    function pick(title, v, btn) {
                      state[title] = v;
                      const p = btn.parentElement;
                      p.querySelectorAll('.pill').forEach(b => b.classList.remove('on'));
                      btn.classList.add('on');
                    }
                    async function submitVotes() {
                      const nick = document.getElementById('nick').value.trim() || '同行伙伴';
                      const sug = document.getElementById('sug').value.trim();
                      const choices = Object.keys(state).map(k => ({ itemTitle: k, vote: state[k] }));
                      await fetch(`/api/v1/public/votes/${token}/submit`, {
                        method: 'POST', headers: {'Content-Type':'application/json'},
                        body: JSON.stringify({ voterNickname: nick, choices, suggestionTitle: sug || null })
                      });
                      alert('投票已提交');
                      load();
                    }
                    load();
                  </script>
                </body>
                </html>
                """.formatted(safeTitle, safeTitle, safeToken);
    }

    private String escapeHtml(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    @Data
    public static class SubmitVoteRequest {
        private String voterNickname;
        private List<ChoicePayload> choices;
        private String suggestionTitle;
        private String suggestionNote;
    }

    @Data
    public static class ChoicePayload {
        private String itemTitle;
        private String vote;
    }
}
