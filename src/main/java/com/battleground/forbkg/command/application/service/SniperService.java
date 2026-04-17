package com.battleground.forbkg.command.application.service;

import com.battleground.forbkg.command.application.DTO.EncounterDetailDTO;
import com.battleground.forbkg.command.application.DTO.MatchSummary;
import com.battleground.forbkg.command.application.DTO.SniperAnalyzeResponse;
import com.battleground.forbkg.command.application.repository.SniperRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.core.json.JsonFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.MappingIterator;
import tools.jackson.databind.ObjectMapper;


import java.io.*;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.GZIPInputStream;

import static reactor.netty.http.HttpConnectionLiveness.log;

@Slf4j
@Service
public class SniperService {
    private final SniperRepository sniperRepository;
    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;

    @Value("${pubg.api.key}") private String apiKey;
    @Value("${pubg.api.base-url}") private String baseUrl;

    public SniperService(SniperRepository sniperRepository) {
        this.sniperRepository = sniperRepository;
        this.restTemplate = new RestTemplate();
        this.objectMapper = new ObjectMapper();
    }

    public SniperAnalyzeResponse analyzeRecentMatches(String myNickname, int offset, int limit) {
        List<String> allIds = fetchMatchIds(myNickname);
        if (allIds.isEmpty()) return new SniperAnalyzeResponse(myNickname, new ArrayList<>());

        int start = Math.min(offset, allIds.size());
        int end = Math.min(offset + limit, allIds.size());
        if (start >= end) return new SniperAnalyzeResponse(myNickname, new ArrayList<>());

        List<String> subIds = allIds.subList(start, end);

        ExecutorService executor = Executors.newFixedThreadPool(5);
        List<CompletableFuture<MatchSummary>> futures = subIds.stream()
                .map(id -> CompletableFuture.supplyAsync(() -> processFullMatchData(id, myNickname), executor))
                .toList();

        List<MatchSummary> history = futures.stream()
                .map(CompletableFuture::join)
                .filter(Objects::nonNull)
                .sorted((a, b) -> b.getMatchDate().compareTo(a.getMatchDate()))
                .toList();

        executor.shutdown();
        return new SniperAnalyzeResponse(myNickname, history);
    }

    private MatchSummary processFullMatchData(String matchId, String myNickname) {
        try {
            String matchUrl = baseUrl + "/matches/" + matchId;
            ResponseEntity<String> matchRes = restTemplate.exchange(matchUrl, HttpMethod.GET, new HttpEntity<>(createHeaders()), String.class);
            JsonNode matchRoot = objectMapper.readTree(matchRes.getBody());

            JsonNode attr = matchRoot.path("data").path("attributes");
            String mapName = convertMapName(attr.path("mapName").asText("Unknown"));
            String matchDate = formatToKST(attr.path("createdAt").asText());

            // 🚨 1. 플레이어 ID 맵핑 및 내 순위 탐색
            Map<String, String> nameToPId = new HashMap<>();
            Map<String, String> pIdToName = new HashMap<>();
            int myRank = 0;

            for (JsonNode inc : matchRoot.path("included")) {
                if ("participant".equals(inc.path("type").asText())) {
                    String pId = inc.path("id").asText();
                    String name = inc.path("attributes").path("stats").path("name").asText("");
                    nameToPId.put(name, pId);
                    pIdToName.put(pId, name);

                    if (myNickname.equalsIgnoreCase(name)) {
                        myRank = inc.path("attributes").path("stats").path("winPlace").asInt(0);
                    }
                }
            }

            // 🚨 2. Roster(팀) 데이터 분석: 우리 팀 명단 & 저격수 팀 ID 확보
            Map<String, String> pIdToRosterId = new HashMap<>();
            for (JsonNode inc : matchRoot.path("included")) {
                if ("roster".equals(inc.path("type").asText())) {
                    String rosterId = inc.path("id").asText();
                    JsonNode participants = inc.path("relationships").path("participants").path("data");
                    for (JsonNode p : participants) {
                        pIdToRosterId.put(p.path("id").asText(), rosterId);
                    }
                }
            }

            String myPId = nameToPId.get(myNickname);
            String myRosterId = pIdToRosterId.get(myPId);
            Set<String> myTeamNames = new HashSet<>();
            Set<String> sniperTeamIds = new HashSet<>();
            Set<String> streamerTeamIds = new HashSet<>();

            // 우리 팀 이름 모으기 & 블랙리스트 유저가 속한 팀 ID 모으기
            for (Map.Entry<String, String> entry : nameToPId.entrySet()) {
                String playerName = entry.getKey();
                String pId = entry.getValue();
                String rosterId = pIdToRosterId.get(pId);

                if (myRosterId != null && myRosterId.equals(rosterId)) {
                    myTeamNames.add(playerName);
                }
                if (sniperRepository.isBlacklisted(playerName)) {
                    sniperTeamIds.add(rosterId);
                }
                if (sniperRepository.isStreamer(playerName)) streamerTeamIds.add(rosterId);
            }

            // Telemetry URL 가져오기
            String telemetryUrl = "";
            for (JsonNode inc : matchRoot.path("included")) {
                if ("asset".equals(inc.path("type").asText())) {
                    telemetryUrl = inc.path("attributes").path("URL").asText();
                    break;
                }
            }

            List<EncounterDetailDTO> encounters = new ArrayList<>();
            int myKills = 0;

            // 🚨 3. Telemetry 정밀 분석 (기절 및 사망 이벤트 분리 적용)
            if (!telemetryUrl.isEmpty()) {
                ResponseEntity<byte[]> telRes = restTemplate.getForEntity(telemetryUrl, byte[].class);
                try (GZIPInputStream gis = new GZIPInputStream(new ByteArrayInputStream(telRes.getBody()));
                     Reader reader = new InputStreamReader(gis, StandardCharsets.UTF_8)) {

                    JsonNode events = objectMapper.readTree(reader);
                    for (JsonNode event : events) {
                        String type = event.path("_T").asText("");

                        // ✅ 확정킬(Kill)과 기절(Groggy) 이벤트를 모두 잡습니다.
                        boolean isKillEvent = "LogPlayerKillV2".equals(type) || "LogPlayerKill".equals(type);
                        boolean isGroggyEvent = "LogPlayerMakeGroggy".equals(type);

                        if (isKillEvent || isGroggyEvent) {

                            // 🚨 기절 이벤트는 'attacker', 킬 이벤트는 'killer'라는 키값을 사용함
                            JsonNode attackerNode = event.has("killer") ? event.path("killer") : event.path("attacker");
                            JsonNode victimNode = event.path("victim");

                            String killerName = attackerNode.path("name").asText("").trim();
                            String victimName = victimNode.path("name").asText("").trim();

                            if (killerName.isEmpty() || victimName.isEmpty()) continue;

                            String killerRoster = pIdToRosterId.getOrDefault(nameToPId.get(killerName), "");
                            String victimRoster = pIdToRosterId.getOrDefault(nameToPId.get(victimName), "");

                            // 1. 우리 팀 관여 여부
                            boolean isMyTeamKiller = myTeamNames.contains(killerName);
                            boolean isMyTeamVictim = myTeamNames.contains(victimName);

                            if (isMyTeamKiller || isMyTeamVictim) {

                                // ✅ 2. 액션 세분화: 내가 주체면 KILL/KNOCK, 피해자면 DEATH/KNOCKED
                                String action = "";
                                if (isGroggyEvent) {
                                    action = isMyTeamKiller ? "KNOCK" : "KNOCKED";
                                } else {
                                    action = isMyTeamKiller ? "KILL" : "DEATH";
                                }

                                String opponentName = isMyTeamKiller ? victimName : killerName;
                                String opponentRoster = isMyTeamKiller ? victimRoster : killerRoster;

                                // 3. 저격수/방송인 타입 식별
                                String sniperType = "NONE";
                                if (sniperRepository.isBlacklisted(opponentName)) {
                                    sniperType = "SNIPER";
                                } else if (sniperRepository.isStreamer(opponentName)) {
                                    sniperType = "STREAMER";
                                } else if (sniperTeamIds.contains(opponentRoster)) {
                                    sniperType = "SNIPER_TEAM";
                                } else if (streamerTeamIds.contains(opponentRoster)) {
                                    sniperType = "STREAMER_TEAM"; // 방송인 팀원 표시용
                                }

                                // 4. 기록 조건: 내가 직접 관여했거나, 상대가 특수 유저인 경우
                                boolean isDirectMe = myNickname.equalsIgnoreCase(killerName) || myNickname.equalsIgnoreCase(victimName);
                                boolean isSpecialUser = !sniperType.equals("NONE");

                                if (isDirectMe || isSpecialUser) {

                                    // 🚨 통계용 내 킬 수는 '확정 킬(KILL)'일 때만 증가시킴
                                    if (isKillEvent && myNickname.equalsIgnoreCase(killerName)) myKills++;

                                    // 무기 식별 로직 (V2 경로 우선 확인)
                                    String rawWeapon = event.path("damageInfo").path("damageCauserName").asText("");
                                    if (rawWeapon.isEmpty() || "None".equalsIgnoreCase(rawWeapon)) {
                                        rawWeapon = event.path("damageCauserName").asText("");
                                    }
                                    if (rawWeapon.isEmpty() || "None".equalsIgnoreCase(rawWeapon)) {
                                        rawWeapon = event.path("damageWeaponName").asText("주먹/차량");
                                    }
                                    String weaponName = parseWeaponName(rawWeapon);

                                    // 거리 보정 로직
                                    double distance = event.path("distance").asDouble(0.0);
                                    if (distance <= 0) {
                                        JsonNode kLoc = attackerNode.path("location"); // location도 통합된 attackerNode에서 가져옴
                                        JsonNode vLoc = victimNode.path("location");
                                        if (!kLoc.isMissingNode() && !vLoc.isMissingNode()) {
                                            double dx = kLoc.path("x").asDouble() - vLoc.path("x").asDouble();
                                            double dy = kLoc.path("y").asDouble() - vLoc.path("y").asDouble();
                                            distance = Math.sqrt(Math.pow(dx, 2) + Math.pow(dy, 2));
                                        }
                                    }

                                    encounters.add(new EncounterDetailDTO(killerName, victimName, weaponName, action, distance / 100.0, sniperType));
                                }
                            }
                        }
                    }
                }
            }
            return new MatchSummary(matchId, mapName, matchDate, myKills, myRank, encounters);
        } catch (Exception e) {
            return null;
        }
    }

    private String parseWeaponName(String raw) {
        if (raw == null || raw.isEmpty() || "None".equalsIgnoreCase(raw)) return "주먹/차량";
        if (raw.contains("Grenade")) return "수류탄";
        if (raw.contains("Molotov")) return "화염병";
        if (raw.contains("Bluezone")) return "자기장";
        if (raw.contains("Dacia") || raw.contains("Uaz") || raw.contains("Coupe")) return "차량";

        String cleaned = raw.replaceAll("(?i)Weap|Item_Weapon_|BP_|_C|Proj", "");
        return switch (cleaned.toUpperCase()) {
            case "HK416" -> "M416";
            case "BERYLM762" -> "베릴";
            case "KAR98K" -> "카구팔";
            case "ACE32" -> "에이스";
            case "DRAGUNOV" -> "드라구노프";
            case "MK12" -> "마크12";
            case "M16A4" -> "엠십육";
            default -> cleaned;
        };
    }

    private String convertMapName(String code) {
        return switch (code) {
            case "Baltic_Main", "Erangel_Main" -> "에란겔";
            case "Desert_Main" -> "미라마";
            case "Savage_Main" -> "사녹";
            case "DihorOtok_Main", "Chimera_Main" -> "비켄디";
            case "Tiger_Main" -> "태이고";
            case "Neon_Main" -> "론도";
            case "Kiki_Main" -> "데스턴";
            default -> code;
        };
    }

    private String formatToKST(String utc) {
        try { return ZonedDateTime.parse(utc).withZoneSameInstant(ZoneId.of("Asia/Seoul")).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")); }
        catch (Exception e) { return utc; }
    }

    private List<String> fetchMatchIds(String name) {
        try {
            String url = baseUrl + "/players?filter[playerNames]=" + name;
            ResponseEntity<String> res = restTemplate.exchange(url, HttpMethod.GET, new HttpEntity<>(createHeaders()), String.class);
            JsonNode root = objectMapper.readTree(res.getBody());
            JsonNode matches = root.path("data").get(0).path("relationships").path("matches").path("data");
            List<String> ids = new ArrayList<>();
            for (JsonNode m : matches) ids.add(m.path("id").asText());
            return ids; // 페이지네이션 처리를 위해 전체 반환
        } catch (Exception e) { return Collections.emptyList(); }
    }

    private HttpHeaders createHeaders() {
        HttpHeaders h = new HttpHeaders();
        h.set("Authorization", "Bearer " + apiKey);
        h.set("Accept", "application/vnd.api+json");
        return h;
    }
}