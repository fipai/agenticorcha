package com.nxin.common.utils;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;

/**
 * @Description: 颜色工具类
 * @Author: wenyongyuan
 * @Date: 2025/5/8
 **/
@Slf4j
public class ColorUtils {

    /**
     * rgba(255, 136, 12, 1) 转 16进制
     *
     * @param rgba
     * @return
     */
    public static String rgbaToHex(String rgba) {
        if (StringUtils.isBlank(rgba)) {
            return "";
        }
        try {
            // 去除所有空格
            rgba = rgba.replaceAll("\\s+", "");
            // 检查格式是否正确
            if (!rgba.matches("rgba\\(\\d{1,3},\\d{1,3},\\d{1,3},(1|1.0|0\\.\\d+)\\)")) {
                return "";
            }
            // 提取RGBA值
            String[] parts = rgba.substring(5, rgba.length() - 1).split(",");
            int r = Integer.parseInt(parts[0]);
            int g = Integer.parseInt(parts[1]);
            int b = Integer.parseInt(parts[2]);
            float a = Float.parseFloat(parts[3]);

            // 验证数值范围
            if (r < 0 || r > 255 || g < 0 || g > 255 || b < 0 || b > 255 || a < 0 || a > 1) {
                throw new IllegalArgumentException("RGBA values out of range: " + rgba);
            }
            // 转换为十六进制
            StringBuilder hex = new StringBuilder("#");
            hex.append(String.format("%02X", r));
            hex.append(String.format("%02X", g));
            hex.append(String.format("%02X", b));

            // 如果alpha不是完全不透明，添加alpha通道
            if (a < 1) {
                int alpha = Math.round(a * 255);
                hex.append(String.format("%02X", alpha));
            }
            return hex.toString();
        } catch (IllegalArgumentException e) {
            log.error("颜色转换失败", e);
            return "";
        }
    }
}
