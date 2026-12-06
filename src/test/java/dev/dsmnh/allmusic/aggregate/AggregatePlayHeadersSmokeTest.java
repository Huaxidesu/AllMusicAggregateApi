package dev.dsmnh.allmusic.aggregate;

import com.coloryr.allmusic.server.core.AllMusic;
import com.coloryr.allmusic.server.core.IMusicApi;
import com.coloryr.allmusic.server.core.music.LyricSave;
import com.coloryr.allmusic.server.core.objs.music.SearchPageObj;
import com.coloryr.allmusic.server.core.objs.music.SongInfoObj;
import com.coloryr.allmusic.server.core.side.IAllMusicLogger;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * 校验聚合源与显式子源入口转发 {@code getPlayHeaders} 行为的冒烟测试。
 */
public final class AggregatePlayHeadersSmokeTest {

    public static void main(String[] args) throws Exception {
        File tempDir = Files.createTempDirectory("agg-smoke").toFile();
        tempDir.deleteOnExit();
        AllMusic.basePath = tempDir;
        AllMusic.log = (IAllMusicLogger) Proxy.newProxyInstance(
                IAllMusicLogger.class.getClassLoader(),
                new Class<?>[]{IAllMusicLogger.class},
                (proxy, method, methodArgs) -> null);
        AggregateHolder.init(tempDir);

        Map<String, IMusicApi> sources = sourcesMap();

        testAggregateRoutesBilibiliHeaders(sources);
        testAggregateRoutesNetapiEmptyHeaders(sources);
        testShellForwardsAndMissingTarget(sources);
        testHandlesLegacyErrorAndRuntimeException(sources);
        testBilibiliMultiPageExtraction();

        System.out.println("ALL 5 AGGREGATE PLAY HEADER SMOKE TESTS PASSED");
    }

    private static void testAggregateRoutesBilibiliHeaders(Map<String, IMusicApi> sources) {
        sources.clear();
        sources.put("bilibili", new StubApi("bilibili") {
            @Override
            public Map<String, String> getPlayHeaders(String id, String url) {
                if (!"BV1GJ411x7h7".equals(id)) {
                    throw new AssertionError("unexpected id: " + id);
                }
                return Collections.singletonMap("Referer", "https://www.bilibili.com/");
            }
        });
        sources.put("netapi", new StubApi("netapi"));

        AggregateApi aggregate = new AggregateApi();
        Map<String, String> result = aggregate.getPlayHeaders(
                "BV1GJ411x7h7", "https://upos-sz-1.bilivideo.com/1.m4a");
        assertEquals("https://www.bilibili.com/", result.get("Referer"), "bilibili header");
    }

    private static void testAggregateRoutesNetapiEmptyHeaders(Map<String, IMusicApi> sources) {
        sources.clear();
        sources.put("bilibili", new StubApi("bilibili") {
            @Override
            public Map<String, String> getPlayHeaders(String id, String url) {
                throw new AssertionError("netapi track should not invoke bilibili");
            }
        });
        sources.put("netapi", new StubApi("netapi"));

        AggregateApi aggregate = new AggregateApi();
        Map<String, String> result = aggregate.getPlayHeaders(
                "33894312", "https://m8.music.126.net/1.mp3");
        assertTrue(result.isEmpty(), "netapi headers empty");
    }

    private static void testShellForwardsAndMissingTarget(Map<String, IMusicApi> sources) {
        sources.clear();
        ShellBilibiliApi biliShell = new ShellBilibiliApi();
        ShellNetapiApi netShell = new ShellNetapiApi();

        assertTrue(biliShell.getPlayHeaders("BV1GJ411x7h7", "https://upos.bilivideo.com/1.m4a").isEmpty(),
                "missing bilibili target");
        assertTrue(netShell.getPlayHeaders("33894312", "https://m8.music.126.net/1.mp3").isEmpty(),
                "missing netapi target");

        sources.put("bilibili", new StubApi("bilibili") {
            @Override
            public Map<String, String> getPlayHeaders(String id, String url) {
                return Collections.singletonMap("Referer", "https://www.bilibili.com/");
            }
        });
        sources.put("netapi", new StubApi("netapi") {
            @Override
            public Map<String, String> getPlayHeaders(String id, String url) {
                return Collections.singletonMap("X-Test", "netapi-ok");
            }
        });

        assertEquals("https://www.bilibili.com/",
                biliShell.getPlayHeaders("BV1GJ411x7h7", "https://upos.bilivideo.com/1.m4a").get("Referer"),
                "shell bilibili forwards");
        assertEquals("netapi-ok",
                netShell.getPlayHeaders("33894312", "https://m8.music.126.net/1.mp3").get("X-Test"),
                "shell netapi forwards");
    }

    private static void testHandlesLegacyErrorAndRuntimeException(Map<String, IMusicApi> sources) {
        sources.clear();
        sources.put("bilibili", new StubApi("bilibili") {
            @Override
            public Map<String, String> getPlayHeaders(String id, String url) {
                throw new NoSuchMethodError("old host");
            }
        });
        sources.put("netapi", new StubApi("netapi") {
            @Override
            public Map<String, String> getPlayHeaders(String id, String url) {
                throw new RuntimeException("boom");
            }
        });

        AggregateApi aggregate = new AggregateApi();
        assertTrue(aggregate.getPlayHeaders("BV1GJ411x7h7", "https://upos.bilivideo.com/1.m4a").isEmpty(),
                "NoSuchMethodError swallowed");
        assertTrue(aggregate.getPlayHeaders("33894312", "https://m8.music.126.net/1.mp3").isEmpty(),
                "RuntimeException swallowed");
    }

    private static void testBilibiliMultiPageExtraction() {
        assertEquals("BV1EkYu63E79",
                Router.extract("bilibili", "https://www.bilibili.com/video/BV1EkYu63E79/"),
                "plain video link");
        assertEquals("BV1EkYu63E79",
                Router.extract("bilibili", "https://www.bilibili.com/video/BV1EkYu63E79/?p=1"),
                "first page omitted");
        assertEquals("BV1EkYu63E79?p=3",
                Router.extract("bilibili", "https://www.bilibili.com/video/BV1EkYu63E79/?p=3&vd_source=abc"),
                "non-first page preserved");
    }

    @SuppressWarnings("unchecked")
    private static Map<String, IMusicApi> sourcesMap() throws Exception {
        Field field = SourceRegistry.class.getDeclaredField("SOURCES");
        field.setAccessible(true);
        return (Map<String, IMusicApi>) field.get(null);
    }

    private static void assertTrue(boolean cond, String label) {
        if (!cond) {
            throw new AssertionError("assertion failed: " + label);
        }
    }

    private static void assertEquals(Object expected, Object actual, String label) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError(label + ": expected=" + expected + " actual=" + actual);
        }
    }

    private static class StubApi implements IMusicApi {
        private final String id;

        StubApi(String id) {
            this.id = id;
        }

        @Override
        public void reload(File path) {
        }

        @Override
        public String getId() {
            return id;
        }

        @Override
        public SongInfoObj getMusic(String id, String player, boolean isList) {
            return null;
        }

        @Override
        public SearchPageObj search(String[] args) {
            return null;
        }

        @Override
        public void setList(String id, Object sender) {
        }

        @Override
        public LyricSave getLyric(String id) {
            return null;
        }

        @Override
        public String getPlayUrl(String id) {
            return null;
        }

        @Override
        public boolean isBusy() {
            return false;
        }

        @Override
        public String getMusicId(String arg) {
            return arg;
        }

        @Override
        public boolean checkId(String id) {
            return true;
        }

        @Override
        public void command(Object sender, String name, String[] args) {
        }

        @Override
        public List<String> tab(Object sender, String name, String[] args) {
            return Collections.emptyList();
        }
    }
}
