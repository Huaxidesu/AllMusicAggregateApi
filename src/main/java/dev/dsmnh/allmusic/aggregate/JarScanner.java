package dev.dsmnh.allmusic.aggregate;

import java.io.File;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * 读取 jar 内的类名清单，供反射实例化音乐源使用。
 */
final class JarScanner {

    private JarScanner() {
    }

    static List<String> listClassNames(File jar) {
        List<String> list = new ArrayList<>();
        JarFile file = null;
        try {
            file = new JarFile(jar);
            Enumeration<JarEntry> entries = file.entries();
            while (entries.hasMoreElements()) {
                JarEntry entry = entries.nextElement();
                String name = entry.getName();
                if (!name.endsWith(".class") || name.startsWith("META-INF/")) {
                    continue;
                }
                list.add(name.substring(0, name.length() - 6).replace('/', '.'));
            }
        } catch (Throwable e) {
            e.printStackTrace();
        } finally {
            if (file != null) {
                try {
                    file.close();
                } catch (Exception ignored) {
                }
            }
        }
        return list;
    }
}
