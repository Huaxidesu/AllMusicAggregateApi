package dev.dsmnh.allmusic.aggregate;

import com.coloryr.allmusic.server.core.AllMusic;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * 聚合 API 的配置文件。
 * <p>
 * 文件名固定为数据目录下的 aggregate.json，与 netapi.json 互不影响。
 */
public class AggregateConfig {

    /**
     * 子源 jar 所在目录（相对数据目录）。
     */
    public String subDirectory = "api/libs";

    /**
     * 输入形态无法判定时使用的音乐源。
     */
    public String defaultSource = "netapi";

    /**
     * 参与自动判定与合并搜索的音乐源，顺序即回退顺序。
     */
    public List<String> sources = new ArrayList<>(Arrays.asList("netapi", "bilibili"));

    /**
     * 合并搜索时每个源取回的条数。
     */
    public int searchPerSource = 8;

    /**
     * 是否展开 163cn.tv / b23.tv 之类的短链。
     * <p>
     * 展开需要在判定形态前发起一次 HTTP 请求；服务器完全无法访问外网时关闭此项。
     */
    public Boolean resolveShortLinks = Boolean.TRUE;

    public static AggregateConfig load(File basePath) {
        File file = new File(basePath, "aggregate.json");
        if (file.exists()) {
            try {
                String text = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
                AggregateConfig config = AllMusic.gson.fromJson(text, AggregateConfig.class);
                if (config != null) {
                    if (config.subDirectory == null || config.subDirectory.isEmpty()) {
                        config.subDirectory = "api/libs";
                    }
                    if (config.defaultSource == null || config.defaultSource.isEmpty()) {
                        config.defaultSource = "netapi";
                    }
                    if (config.sources == null || config.sources.isEmpty()) {
                        config.sources = new ArrayList<>(Arrays.asList("netapi", "bilibili"));
                    }
                    if (config.searchPerSource <= 0) {
                        config.searchPerSource = 8;
                    }
                    if (config.resolveShortLinks == null) {
                        config.resolveShortLinks = Boolean.TRUE;
                    }
                    return config;
                }
            } catch (Exception e) {
                AllMusic.log.data("<light_purple>[聚合API]<red>读取 aggregate.json 失败，使用默认配置");
                e.printStackTrace();
            }
        }
        AggregateConfig config = new AggregateConfig();
        config.save(basePath);
        return config;
    }

    public void save(File basePath) {
        try {
            if (!basePath.exists()) {
                basePath.mkdirs();
            }
            File file = new File(basePath, "aggregate.json");
            Writer writer = new OutputStreamWriter(new FileOutputStream(file), StandardCharsets.UTF_8);
            writer.write(AllMusic.gson.toJson(this));
            writer.close();
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}