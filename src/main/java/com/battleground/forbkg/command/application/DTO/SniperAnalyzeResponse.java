package com.battleground.forbkg.command.application.DTO;

import java.util.List;

public class SniperAnalyzeResponse {
    private String targetPlayer;
    private List<MatchSummary> matchHistory;

    public SniperAnalyzeResponse(String targetPlayer, List<MatchSummary> matchHistory) {
        this.targetPlayer = targetPlayer;
        this.matchHistory = matchHistory;
    }

    public String getTargetPlayer() { return targetPlayer; }
    public List<MatchSummary> getMatchHistory() { return matchHistory; }
}
