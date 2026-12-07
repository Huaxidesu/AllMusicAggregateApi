package dev.dsmnh.allmusic.aggregate;

import com.coloryr.allmusic.server.core.AllMusic;
import com.coloryr.allmusic.server.core.IMusicApi;

import java.io.File;
import java.lang.reflect.Modifier;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 子音乐源装载器。
 * <p>
 * AllMusic 只扫描数据目录下 api 目录的顶层 jar 且不递归，因此子源 jar 放在
 * api/libs 下不会被插件直接加载，而由本类自行装载后交由聚合类转发。
 */
public final class SourceRegistry {

    private static final Map<String, IMusicApi> SOURCES = new LinkedHashMap<>();

    private static boolean loaded = false;

    private SourceRegistry() {
    }

    public static synchronized void reload(File path) {
        if (path == null || loaded) {
            return;
        }
        loaded = true;

        AggregateConfig config = AggregateHolder.getConfig();
        File dir = new File(path, config.subDirectory);
        if (!dir.isDirectory()) {
            AllMusic.log.data("<light_purple>[聚合API]<red>子源目录不存在：" + dir.getAbsolutePath());
            return;
        }

        File[] jars = dir.listFiles((d, name) -> name.endsWith(".jar"));
        if (jars == null || jars.length == 0) {
            AllMusic.log.data("<light_purple>[聚合API]<red>子源目录内没有 jar：" + dir.getAbsolutePath());
            return;
        }

        for (File jar : jars) {
            loadJar(jar);
        }

        if (SOURCES.isEmpty()) {
            AllMusic.log.data("<light_purple>[聚合API]<red>没有装载到任何子源");
            return;
        }
        for (IMusicApi api : SOURCES.values()) {
            try {
                api.reload(path);
            } catch (Throwable e) {
                AllMusic.log.data("<light_purple>[聚合API]<red>子源初始化失败：" + api.getId());
                e.printStackTrace();
            }
        }
    }

    private static void loadJar(File jar) {
        try {
            URLClassLoader loader = new URLClassLoader(new URL[]{jar.toURI().toURL()},
                    IMusicApi.class.getClassLoader());
            List<String> classNames = JarScanner.listClassNames(jar);
            for (String className : classNames) {
                Class<?> clazz;
                try {
                    clazz = loader.loadClass(className);
                } catch (Throwable e) {
                    continue;
                }
                if (clazz.isInterface() || clazz.isEnum()
                        || Modifier.isAbstract(clazz.getModifiers())
                        || !IMusicApi.class.isAssignableFrom(clazz)) {
                    continue;
                }
                try {
                    IMusicApi api = (IMusicApi) clazz.getDeclaredConstructor().newInstance();
                    String id = api.getId();
                    if (id == null || id.isEmpty()) {
                        continue;
                    }
                    if (SOURCES.containsKey(id)) {
                        AllMusic.log.data("<light_purple>[聚合API]<yellow>子源重复，忽略：" + id);
                        continue;
                    }
                    SOURCES.put(id, api);
                    AllMusic.log.data("<light_purple>[聚合API]<yellow>装载子源：" + id
                            + " (" + jar.getName() + ")");
                } catch (Throwable e) {
                    AllMusic.log.data("<light_purple>[聚合API]<red>子源实例化失败：" + className);
                    e.printStackTrace();
                }
            }
        } catch (Throwable e) {
            AllMusic.log.data("<light_purple>[聚合API]<red>子源 jar 装载失败：" + jar.getName());
            e.printStackTrace();
        }
    }

    public static IMusicApi get(String id) {
        return id == null ? null : SOURCES.get(id);
    }

    public static boolean isEmpty() {
        return SOURCES.isEmpty();
    }

    public static List<String> ids() {
        return new ArrayList<>(SOURCES.keySet());
    }

    /**
     * 安全转发子音乐源的播放请求头查询；若子源缺失或宿主机不支持该接口，回落为空映射。
     *
     * @param api 目标子音乐源
     * @param id  规范化后的曲目编号
     * @param url 解析得到的播放地址
     * @return 子音乐源声明的 HTTP 请求头映射
     */
    static Map<String, String> forwardPlayHeaders(IMusicApi api, String id, String url) {
        if (api == null || id == null || url == null) {
            return Collections.emptyMap();
        }
        try {
            Map<String, String> headers = api.getPlayHeaders(id, url);
            return headers == null ? Collections.emptyMap() : headers;
        } catch (Throwable ignored) {
            return Collections.emptyMap();
        }
    }

    /**
     * 安全转发子音乐源的备用播放地址查询；若子源缺失或宿主机不支持该接口，回落为空列表。
     *
     * @param api 目标子音乐源
     * @param id  规范化后的曲目编号
     * @return 子音乐源返回的备用播放地址列表
     */
    static List<String> forwardPlayBackupUrls(IMusicApi api, String id) {
        if (api == null || id == null) {
            return Collections.emptyList();
        }
        try {
            List<String> urls = api.getPlayBackupUrls(id);
            return urls == null ? Collections.emptyList() : urls;
        } catch (Throwable ignored) {
            return Collections.emptyList();
        }
    }
}
