package com.mybrowser.core;

import android.content.Context;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

/**
 * 云同步服务接口（2.0 预留）：登录账号后把收藏、最近搜索与访问记录推送到云端。
 * 目前提供本机模拟实现 {@link LocalCloudService}，未来接入真实云服务时只需替换实现。
 */
public interface CloudService {

    /** 推送某个账号作用域的同步数据，返回是否成功。 */
    boolean push(String scope, String payload);

    /** 拉取某个账号作用域最近一次推送的数据；没有则返回 null。 */
    String pull(String scope);

    /** 本机文件版“云服务”实现：数据落在 filesDir/cloud/&lt;scope&gt;.json，方便离线演示与后续替换。 */
    final class LocalCloudService implements CloudService {
        private final Context ctx;

        public LocalCloudService(Context c) {
            this.ctx = c.getApplicationContext();
        }

        private File dir() {
            File d = new File(ctx.getFilesDir(), "cloud");
            if (!d.exists()) {
                //noinspection ResultOfMethodCallIgnored
                d.mkdirs();
            }
            return d;
        }

        private File fileOf(String scope) {
            String safe = scope == null ? "" : scope.replaceAll("[^a-zA-Z0-9_\\-]", "_");
            return new File(dir(), safe + ".json");
        }

        @Override
        public boolean push(String scope, String payload) {
            if (scope == null || scope.isEmpty() || payload == null) return false;
            try (FileOutputStream out = new FileOutputStream(fileOf(scope))) {
                out.write(payload.getBytes(StandardCharsets.UTF_8));
                out.flush();
                return true;
            } catch (Exception e) {
                return false;
            }
        }

        @Override
        public String pull(String scope) {
            if (scope == null || scope.isEmpty()) return null;
            File f = fileOf(scope);
            if (!f.exists()) return null;
            try (FileInputStream in = new FileInputStream(f)) {
                byte[] buf = new byte[(int) Math.min(f.length(), 4 * 1024 * 1024)];
                int total = 0;
                while (total < buf.length) {
                    int r = in.read(buf, total, buf.length - total);
                    if (r < 0) break;
                    total += r;
                }
                return new String(buf, 0, total, StandardCharsets.UTF_8);
            } catch (Exception e) {
                return null;
            }
        }
    }
}
