package com.battleground.forbkg.command.application.DTO;

public class EncounterDetailDTO {
    private String attacker;      // 공격자 닉네임
    private String victim;        // 피해자 닉네임
    private String weapon;        // 사용 무기
    private String action;        // 내(또는 우리 팀) 기준 교전 결과: KILL / DEATH
    private double distance;      // 거리 (m)
    private String sniperType;    // 분류: "SNIPER"(저격수 본인), "SNIPER_TEAM"(저격수 팀원), "NONE"(일반)

    public EncounterDetailDTO(String attacker, String victim, String weapon, String action, double distance, String sniperType) {
        this.attacker = attacker;
        this.victim = victim;
        this.weapon = weapon;
        this.action = action;
        this.distance = distance;
        this.sniperType = sniperType;
    }

    // React에서 JSON으로 읽을 수 있도록 Getter 제공
    public String getAttacker() { return attacker; }
    public String getVictim() { return victim; }
    public String getWeapon() { return weapon; }
    public String getAction() { return action; }
    public double getDistance() { return distance; }
    public String getSniperType() { return sniperType; }
}
