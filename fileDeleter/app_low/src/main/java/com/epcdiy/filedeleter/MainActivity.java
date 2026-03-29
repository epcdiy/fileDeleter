package com.epcdiy.filedeleter;


import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.Settings;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;


import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

public class MainActivity extends AppCompatActivity {

    private static final String TARGET_PREFIX = "fdtest_";
    private static final String BACKUP_FOLDER_NAME = "FileDeleterBackup";
    private TextView tvStatus;
    private StringBuilder logBuilder = new StringBuilder();
    private static final int REQUEST_CODE = 100;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        tvStatus = findViewById(R.id.tvStatus);
        Button btnStart = findViewById(R.id.btnStart);

        btnStart.setOnClickListener(v -> {
            // 检查并申请权限
            if (ActivityCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this,
                        new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQUEST_CODE);
            } else {
                updateUI("已经有权限了！");
            }
        });
        Button btnStart2 = findViewById(R.id.btnStart2);

        btnStart2.setOnClickListener(v -> {
            if (ActivityCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    != PackageManager.PERMISSION_GRANTED) {
                updateUI("请先点授权！");
            } else {
                startBypassDeletion();
            }
        });
        updateUI("提示：仅处理文件名前缀为 " + TARGET_PREFIX + " 的照片（jpg/jpeg/png），且先备份后删除。备份目录：Pictures/" + BACKUP_FOLDER_NAME);
    }

    // 1. 检查权限 (Android 11+)
    private boolean checkStoragePermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return Environment.isExternalStorageManager();
        }
        return true; // 低版本略过
    }

    // 2. 申请“所有文件访问权限”
    private void requestStoragePermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                Intent intent = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION);
                intent.addCategory("android.intent.category.DEFAULT");
                intent.setData(Uri.parse(String.format("package:%s", getPackageName())));
                startActivity(intent);
            } catch (Exception e) {
                Intent intent = new Intent();
                intent.setAction(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION);
                startActivity(intent);
            }
        }
    }

    // 3. 开始执行删除逻辑
    private void startBypassDeletion() {
        File dcimDir = new File(Environment.getExternalStorageDirectory(), "DCIM");
        if (!dcimDir.exists()) {
            updateUI("未找到 DCIM 目录");
            return;
        }
        File backupDir = prepareBackupDir();
        if (backupDir == null) {
            updateUI("备份目录创建失败，已取消处理");
            return;
        }

        new Thread(() -> {
            traverseAndBackupDelete(dcimDir, backupDir);
            runOnUiThread(() -> Toast.makeText(this, "处理完成（仅特定命名照片）", Toast.LENGTH_SHORT).show());
        }).start();
    }

    private void traverseAndBackupDelete(File dir, File backupDir) {
        File[] files = dir.listFiles();
        if (files == null) return;

        for (File file : files) {
            if (file.isDirectory()) {
                traverseAndBackupDelete(file, backupDir);
            } else {
                String fileName = file.getName();
                if (isTargetPhoto(fileName)) {
                    boolean backedUp = backupFile(file, backupDir);
                    boolean deleted = backedUp && file.delete();
                    String msg;
                    if (!backedUp) {
                        msg = "[跳过-备份失败] " + file.getAbsolutePath();
                    } else {
                        msg = (deleted ? "[已备份并删除] " : "[删除失败] ") + file.getAbsolutePath();
                    }
                    updateUI(msg);
                }
            }
        }
    }

    private boolean isTargetPhoto(String name) {
        if (name == null) return false;
        String n = name.toLowerCase();
        return n.startsWith(TARGET_PREFIX)
                && (n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png"));
    }

    private boolean backupFile(File source, File backupDir) {
        File outFile = buildUniqueBackupFile(backupDir, source.getName());
        try (InputStream inputStream = new FileInputStream(source);
             OutputStream outputStream = new FileOutputStream(outFile)) {
            copyStream(inputStream, outputStream);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private File prepareBackupDir() {
        File picturesDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES);
        File backupDir = new File(picturesDir, BACKUP_FOLDER_NAME);
        if (backupDir.exists() || backupDir.mkdirs()) {
            return backupDir;
        }

        File appExternal = getExternalFilesDir(Environment.DIRECTORY_PICTURES);
        if (appExternal == null) {
            return null;
        }
        File fallbackDir = new File(appExternal, BACKUP_FOLDER_NAME);
        if (fallbackDir.exists() || fallbackDir.mkdirs()) {
            return fallbackDir;
        }
        return null;
    }

    private File buildUniqueBackupFile(File backupDir, String fileName) {
        File target = new File(backupDir, fileName);
        if (!target.exists()) {
            return target;
        }

        int dot = fileName.lastIndexOf('.');
        String baseName = dot > 0 ? fileName.substring(0, dot) : fileName;
        String extension = dot > 0 ? fileName.substring(dot) : "";
        int index = 1;
        while (target.exists()) {
            target = new File(backupDir, baseName + "_" + index + extension);
            index++;
        }
        return target;
    }

    private void copyStream(InputStream inputStream, OutputStream outputStream) throws Exception {
        byte[] buffer = new byte[8192];
        int len;
        while ((len = inputStream.read(buffer)) != -1) {
            outputStream.write(buffer, 0, len);
        }
        outputStream.flush();
    }

    private void updateUI(String msg) {
        runOnUiThread(() -> {
            logBuilder.append(msg).append("\n");
            tvStatus.setText(logBuilder.toString());
        });
    }
}