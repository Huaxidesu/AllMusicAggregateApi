package dev.dsmnh.allmusic.aggregate;

import com.coloryr.allmusic.server.core.IMusicApi;
import com.coloryr.allmusic.server.core.music.LyricSave;
import com.coloryr.allmusic.server.core.objs.music.SearchPageObj;
import com.coloryr.allmusic.server.core.objs.music.SongInfoObj;

import java.io.File;
import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * 验证聚合层与显式入口对 {@code getPlayBackupUrls} 的路由与异常隔离。
 */
public final class AggregateFallbackSmokeTest {

    public static void main(String[] args) throws Exception {
        Field sourcesField = SourceRegistry.class.getDeclaredField("SOURCES");
        sourcesField.setAccessible(true);
        @SuppressWarnings("unchecked")
        Map<String, IMusicApi> sources = (Map<String, IMusicApi>) sourcesField.get(null);
        sources.clear();

        IMusicApi throwing = new StubApi("broken") {
            @Override
            public List<String> getPlayBackupUrls(String id) {
                throw new IllegalStateException("subsource boom");
            }
        };
        assertTrue(SourceRegistry.forwardPlayBackupUrls(null, "id").isEmpty(), "null source");
        assertTrue(SourceRegistry.forwardPlayBackupUrls(throwing, "id").isEmpty(), "throwing source");

        IMusicApi biliStub = new StubApi("bilibili") {
            @Override
            public List<String> getPlayBackupUrls(String id) {
                if (!"BV1GJ411x7h7".equals(id)) {
                    throw new AssertionError("unexpected bili id: " + id);
                }
                return Arrays.asList(
                        "https://upos-sz-mirrorcos.bilivideo.com/b1.m4a",
                        "https://xy220.mcdn.bilivideo.cn:8082/b2.m4a");
            }
        };
        IMusicApi netStub = new StubApi("netapi") {
            @Override
            public List<String> getPlayBackupUrls(String id) {
                if (!"33894312".equals(id)) {
                    throw new AssertionError("unexpected net id: " + id);
                }
                return Collections.singletonList("https://m7.music.126.net/backup.mp3");
            }
        };
        sources.put("bilibili", biliStub);
        sources.put("netapi", netStub);

        AggregateApi aggregate = new AggregateApi();
        List<String> biliBackups = aggregate.getPlayBackupUrls("https://www.bilibili.com/video/BV1GJ411x7h7");
        assertEquals(2, biliBackups.size(), "aggregate bilibili backup count");
        assertEquals("https://upos-sz-mirrorcos.bilivideo.com/b1.m4a", biliBackups.get(0), "bili backup 0");

        List<String> netBackups = aggregate.getPlayBackupUrls("https://music.163.com/#/song?id=33894312");
        assertEquals(1, netBackups.size(), "aggregate netapi backup count");
        assertEquals("https://m7.music.126.net/backup.mp3", netBackups.get(0), "net backup 0");

        ShellBilibiliApi biliShell = new ShellBilibiliApi();
        assertEquals(2, biliShell.getPlayBackupUrls("BV1GJ411x7h7").size(), "shell bili backup");

        ShellNetapiApi netShell = new ShellNetapiApi();
        assertEquals(1, netShell.getPlayBackupUrls("33894312").size(), "shell netapi backup");

        sources.clear();
        assertTrue(aggregate.getPlayBackupUrls("BV1GJ411x7h7").isEmpty(), "empty when unloaded");
        System.out.println("AggregateFallbackSmokeTest PASSED");
    }

    private static void assertTrue(boolean cond, String label) {
        if (!cond) {
            throw new AssertionError("Expected true: " + label);
        }
    }

    private static void assertEquals(Object expected, Object actual, String label) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError(label + ": expected=" + expected + " actual=" + actual);
        }
    }

    private abstract static class StubApi implements IMusicApi {
        private final String id;

        StubApi(String id) {
            this.id = id;
        }

        @Override public void reload(File path) {}
        @Override public String getId() { return id; }
        @Override public SongInfoObj getMusic(String id, String player, boolean isList) { return null; }
        @Override public SearchPageObj search(String[] args) { return null; }
        @Override public void setList(String id, Object sender) {}
        @Override public LyricSave getLyric(String id) { return new LyricSave(); }
        @Override public String getPlayUrl(String id) { return null; }
        @Override public boolean isBusy() { return false; }
        @Override public String getMusicId(String arg) { return arg; }
        @Override public boolean checkId(String id) { return true; }
        @Override public void command(Object sender, String name, String[] args) {}
        @Override public List<String> tab(Object sender, String name, String[] args) {
            return Collections.emptyList();
        }
    }
}
