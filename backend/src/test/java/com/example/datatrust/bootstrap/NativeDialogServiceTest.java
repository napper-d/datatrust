package com.example.datatrust.bootstrap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.example.datatrust.config.BootstrapProperties;
import com.example.datatrust.config.PackLocator;
import com.example.datatrust.config.PackProperties;
import com.example.datatrust.config.RepoRoot;
import com.example.datatrust.web.ApiException;
import com.example.datatrust.web.ErrorCode;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** 原生对话框服务的参数校验（不真正弹出对话框）。 */
class NativeDialogServiceTest {

    @TempDir
    Path temp;

    private NativeDialogService service() {
        PackLocator locator = new PackLocator(new PackProperties(temp.resolve("packs").toString()));
        return new NativeDialogService(
                new BootstrapProperties("python", "powershell", "", "", 5), new RepoRoot(locator));
    }

    @Test
    void openDirectoryRejectsMissingOrBlankPath() {
        ApiException blank = assertThrows(ApiException.class, () -> service().openDirectory(" "));
        assertEquals(ErrorCode.INVALID_REQUEST, blank.getCode());
        ApiException missing = assertThrows(ApiException.class,
                () -> service().openDirectory(temp.resolve("nope").toString()));
        assertEquals(ErrorCode.INVALID_REQUEST, missing.getCode());
        assertTrue(missing.getMessage().contains("目录不存在"));
    }

    @Test
    void chooseDirectoryRequiresWindows() {
        String os = System.getProperty("os.name", "");
        if (os.toLowerCase().contains("win")) {
            return; // Windows 上会真的弹对话框，跳过该分支。
        }
        ApiException ex = assertThrows(ApiException.class, () -> service().chooseDirectory("t", null));
        assertEquals(ErrorCode.INVALID_REQUEST, ex.getCode());
        assertTrue(ex.getMessage().contains("仅支持 Windows"));
    }
}
