package com.battleground.forbkg.command.application.DTO;

import java.util.List;

public class MatchSummary {
    private String matchId;
    private String mapName;
    private String matchDate;
    private int myKills;
    private int rank;
    private List<EncounterDetailDTO> encounters;

    public MatchSummary(String matchId, String mapName, String matchDate,int myKills,int rank, List<EncounterDetailDTO> encounters) {
        this.matchId = matchId;
        this.mapName = mapName;
        this.matchDate = matchDate;
        this.myKills = myKills;
        this.rank = rank;
        this.encounters = encounters;
    }

    public String getMatchId() { return matchId; }
    public String getMapName() { return mapName; }
    public String getMatchDate() { return matchDate; }
    public int getMyKills() { return myKills; }
    public int getRank() { return rank; }
    public List<EncounterDetailDTO> getEncounters() { return encounters; }
}
