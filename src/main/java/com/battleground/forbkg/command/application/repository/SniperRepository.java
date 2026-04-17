package com.battleground.forbkg.command.application.repository;

import jakarta.annotation.PostConstruct;
import org.springframework.stereotype.Repository;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@Repository
public class SniperRepository {
    private final Set<String> blacklist = ConcurrentHashMap.newKeySet();
    private final Set<String> streamers = ConcurrentHashMap.newKeySet();
    private final Map<String, Integer> encounterHistory = new ConcurrentHashMap<>();

    @PostConstruct
    public void init() {
        System.out.println("==================================================");
        System.out.println("🔍 [데이터 로드 시작] 프로젝트 루트 폴더에서 설정을 읽어옵니다.");

        // 1. 블랙리스트 로드
        loadListFromFile("blacklist.txt", blacklist, "⛔ 블랙리스트");

        // 2. 방송인 리스트 로드
        loadListFromFile("bj.txt", streamers, "🎥 방송인");

        System.out.println("==================================================");
    }

    /**
     * 파일로부터 닉네임을 읽어와서 메모리(Set)에 적재하는 공통 메서드
     */
    private void loadListFromFile(String fileName, Set<String> targetSet, String label) {
        Path path = Paths.get(fileName);

        try {
            if (Files.exists(path)) {
                List<String> lines = Files.readAllLines(path);
                for (String line : lines) {
                    // 유령문자, 쉼표 제거 후 소문자로 통일 (Case-Insensitive)
                    String cleanNickname = line.replace("\uFEFF", "").replace(",", "").trim().toLowerCase();
                    if (!cleanNickname.isEmpty()) {
                        targetSet.add(cleanNickname);
                    }
                }
                System.out.println("✅ " + label + ": " + targetSet.size() + "명 적재 완료! " + targetSet);
            } else {
                System.err.println("🚨 [경고] " + fileName + " 파일을 찾을 수 없습니다! 위치: " + path.toAbsolutePath());
            }
        } catch (IOException e) {
            System.err.println("🚨 " + label + " 로드 실패: " + e.getMessage());
        }
    }

    // 블랙리스트 확인
    public boolean isBlacklisted(String nickname) {
        if (nickname == null) return false;
        return blacklist.contains(nickname.trim().toLowerCase());
    }

    // ✅ 방송인 확인 메서드 추가
    public boolean isStreamer(String nickname) {
        if (nickname == null) return false;
        return streamers.contains(nickname.trim().toLowerCase());
    }

    // 마주친 횟수 증가 및 반환
    public int incrementAndGetEncounter(String nickname) {
        if (nickname == null) return 0;
        String key = nickname.trim().toLowerCase();
        encounterHistory.merge(key, 1, Integer::sum);
        return encounterHistory.get(key);
    }
}
