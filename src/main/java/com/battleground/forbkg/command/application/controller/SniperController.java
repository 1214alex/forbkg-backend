package com.battleground.forbkg.command.application.controller;

import com.battleground.forbkg.command.application.DTO.SniperAnalyzeResponse;

import com.battleground.forbkg.command.application.service.SniperService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/sniper")
@CrossOrigin(origins = {"http://localhost:3000","https://forbkg-client-k7im1shql-1214alexs-projects.vercel.app","https://forbkg-client.vercel.app/","https://forbkg.site"})
public class SniperController {
    private final SniperService sniperService;

    public SniperController(SniperService sniperService) {
        this.sniperService = sniperService;
    }

    @GetMapping("/analyze/{nickname}")
    public ResponseEntity<SniperAnalyzeResponse> checkSniper(
            @PathVariable String nickname,
            @RequestParam(defaultValue = "0") int offset, // 🚨 추가
            @RequestParam(defaultValue = "5") int limit   // 🚨 추가
    ) {
        // 1. Service에 offset과 limit을 전달하여 부분 분석 수행
        SniperAnalyzeResponse result = sniperService.analyzeRecentMatches(nickname, offset, limit);

        // 2. 결과 반환
        return ResponseEntity.ok(result);
    }
}
