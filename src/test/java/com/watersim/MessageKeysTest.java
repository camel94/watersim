package com.watersim;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

// 한국어(messages.properties)와 일본어(messages_ja.properties) 메시지 파일이 서로 맞는지 확인한다.
// 번역을 한쪽에만 넣고 다른 쪽을 빼먹는 실수를 실행 전에 잡아 준다.
class MessageKeysTest {

    private static Properties load(String fileName) throws IOException {
        // 스프링과 같이 UTF-8 로 읽는다
        try (InputStream in = MessageKeysTest.class.getClassLoader().getResourceAsStream(fileName)) {
            assertTrue(in != null, fileName + " 파일을 찾을 수 없습니다.");
            Properties p = new Properties();
            p.load(new InputStreamReader(in, StandardCharsets.UTF_8));
            return p;
        }
    }

    @Test
    void koreanAndJapaneseHaveTheSameKeys() throws IOException {
        Set<String> ko = new TreeSet<>(load("messages.properties").stringPropertyNames());
        Set<String> ja = new TreeSet<>(load("messages_ja.properties").stringPropertyNames());

        Set<String> onlyKo = new TreeSet<>(ko);
        onlyKo.removeAll(ja);
        Set<String> onlyJa = new TreeSet<>(ja);
        onlyJa.removeAll(ko);

        assertTrue(onlyKo.isEmpty(), "일본어 파일에 없는 키: " + onlyKo);
        assertTrue(onlyJa.isEmpty(), "한국어 파일에 없는 키: " + onlyJa);
    }

    @Test
    void noValueIsBlank() throws IOException {
        for (String file : new String[]{"messages.properties", "messages_ja.properties"}) {
            Properties p = load(file);
            for (String key : p.stringPropertyNames()) {
                assertFalse(p.getProperty(key).isBlank(), file + " 의 " + key + " 값이 비어 있습니다.");
            }
        }
    }

    @Test
    void japaneseValuesAreNotKoreanText() throws IOException {
        // 번역하지 않고 한국어를 그대로 둔 항목을 찾는다 (일본어 파일에 한글이 있으면 실패)
        Properties ja = load("messages_ja.properties");
        for (String key : ja.stringPropertyNames()) {
            assertFalse(ja.getProperty(key).matches(".*[가-힣].*"), "일본어 파일에 한글이 남아 있습니다: " + key);
        }
    }

    @Test
    void placeholdersMatch() throws IOException {
        // {0}, {1} 같은 자리표시자 개수가 두 언어에서 같아야 한다
        Properties ko = load("messages.properties");
        Properties ja = load("messages_ja.properties");
        Pattern p = Pattern.compile("\\{\\d+[,}]");
        for (String key : ko.stringPropertyNames()) {
            if (ja.getProperty(key) == null) {
                continue; // 키가 빠진 것은 koreanAndJapaneseHaveTheSameKeys 가 알려 준다
            }
            assertEquals(count(p, ko.getProperty(key)), count(p, ja.getProperty(key)), key + " 의 자리표시자 개수가 다릅니다.");
        }
    }

    @Test
    void templatesOnlyUseExistingKeys() throws IOException {
        // 화면(html)에서 쓰는 #{키} 가 모두 메시지 파일에 있는지 확인한다
        Set<String> defined = load("messages.properties").stringPropertyNames();
        Pattern use = Pattern.compile("#\\{([A-Za-z0-9_.]+)");
        Path dir = Path.of("src/main/resources/templates");
        assertTrue(Files.isDirectory(dir), "templates 폴더를 찾을 수 없습니다 (프로젝트 맨 위 폴더에서 테스트를 실행하세요).");

        try (Stream<Path> files = Files.walk(dir)) {
            for (Path f : (Iterable<Path>) files.filter(x -> x.toString().endsWith(".html"))::iterator) {
                Matcher m = use.matcher(Files.readString(f, StandardCharsets.UTF_8));
                while (m.find()) {
                    assertTrue(defined.contains(m.group(1)), f.getFileName() + " 에서 쓰는 키가 메시지 파일에 없습니다: " + m.group(1));
                }
            }
        }
    }

    @Test
    void javaMessageKeysExist() throws IOException {
        // 자바 코드에서 메시지 키로 쓰는 문자열("error.xxx", "tank.flash.xxx" 등)이 메시지 파일에 있는지 확인한다
        Set<String> defined = load("messages.properties").stringPropertyNames();
        Pattern use = Pattern.compile("\"((?:error|tank\\.flash|admin\\.[a-z]+\\.flash)\\.[A-Za-z0-9_.]+)\"");
        Path dir = Path.of("src/main/java");
        assertTrue(Files.isDirectory(dir), "src/main/java 폴더를 찾을 수 없습니다 (프로젝트 맨 위 폴더에서 테스트를 실행하세요).");
        int found = 0;
        try (Stream<Path> files = Files.walk(dir)) {
            for (Path f : (Iterable<Path>) files.filter(x -> x.toString().endsWith(".java"))::iterator) {
                Matcher m = use.matcher(Files.readString(f, StandardCharsets.UTF_8));
                while (m.find()) {
                    found++;
                    assertTrue(defined.contains(m.group(1)), f.getFileName() + " 에서 쓰는 키가 메시지 파일에 없습니다: " + m.group(1));
                }
            }
        }
        assertTrue(found > 0, "자바 코드에서 메시지 키를 하나도 찾지 못했습니다. 검사 패턴을 확인하세요.");
    }

    @Test
    void jsKeysExistInMessagesAndLayout() throws IOException {
        // 자바스크립트의 t('js.xxx', ...) 키가 메시지 파일과 layout.html 의 i18nScript 에 모두 있는지 확인한다
        Set<String> defined = load("messages.properties").stringPropertyNames();
        String layout = Files.readString(Path.of("src/main/resources/templates/fragments/layout.html"), StandardCharsets.UTF_8);
        Pattern use = Pattern.compile("\\bt\\('(js\\.[A-Za-z0-9_.]*[A-Za-z0-9_])'");
        // 수도 이름은 't(\'js.outlet.\' + key)' 처럼 이어 붙여 쓰므로 네 가지를 직접 확인한다
        for (String k : new String[]{"shower", "dishes", "carwash", "laundry"}) {
            assertTrue(defined.contains("js.outlet." + k), "js.outlet." + k + " 가 메시지 파일에 없습니다.");
            assertTrue(layout.contains("'outlet." + k + "': /*[[#{js.outlet." + k + "}]]*/"), "js.outlet." + k + " 가 layout.html 에 없습니다.");
        }
        Path dir = Path.of("src/main/resources/static/js");
        assertTrue(Files.isDirectory(dir), "static/js 폴더를 찾을 수 없습니다.");
        try (Stream<Path> files = Files.walk(dir)) {
            for (Path f : (Iterable<Path>) files.filter(x -> x.toString().endsWith(".js"))::iterator) {
                Matcher m = use.matcher(Files.readString(f, StandardCharsets.UTF_8));
                while (m.find()) {
                    String key = m.group(1);
                    assertTrue(defined.contains(key), f.getFileName() + " 에서 쓰는 키가 메시지 파일에 없습니다: " + key);
                    assertTrue(layout.contains("#{" + key + "}"), f.getFileName() + " 의 키가 layout.html(i18nScript)에 없습니다: " + key);
                    // layout.html 에서는 "js." 를 뺀 이름으로 담긴다 (JS 의 t() 도 같은 규칙으로 꺼낸다)
                    assertTrue(layout.contains("'" + key.substring(3) + "': /*[[#{" + key + "}]]*/"), f.getFileName() + " 의 키 이름이 i18nScript 의 이름과 다릅니다: " + key);
                }
            }
        }
    }

    private static int count(Pattern p, String s) {
        Matcher m = p.matcher(s);
        int n = 0;
        while (m.find()) n++;
        return n;
    }
}
