package com.nxin.chatbot.common.upload.domain;

import org.springframework.http.MediaType;

/**
 * 可识别的类型
 *
 * @author lyf
 */
public enum FileType {
    word, excel, ppt, txt, pdf, music, video, image, swf, ebook, csv, map, undefined;
    private static String[] typeIcon = new String[]{
            "https://files.nxin.com/mobile/public/word.png",
            "https://files.nxin.com/mobile/public/excel.png",
            "https://files.nxin.com/mobile/public/ppt.png",
            "https://files.nxin.com/mobile/public/txt.png",
            "https://files.nxin.com/mobile/public/pdf.png",
            "https://files.nxin.com/mobile/public/music.png",
            "https://files.nxin.com/mobile/public/video.png",
            "https://files.nxin.com/mobile/public/image.png",
            "https://files.nxin.com/mobile/public/swf.png",
            "https://files.nxin.com/mobile/public/ebook.png",
            "https://files.nxin.com/mobile/public/csv.png",
            "https://files.nxin.com/mobile/public/map.png",
            "https://files.nxin.com/mobile/public/undefined.png"
    };
    private static String[] typeString = new String[]{
            "word",
            "excel",
            "ppt",
            "txt",
            "pdf",
            "music",
            "video",
            "image",
            "flash",
            "ebook",
            "csv",
            "map",
            "undefined"
    };

    private static String[] typeSuffix = new String[]{
            ".doc,.docx,.wps",
            ".xls,.xlsx,.et",
            ".ppt,.pptx",
            ".txt",
            ".pdf",
            ".mp3,.wma,.wav,.ape,.acc,.amr",
            ".mkv,.mp4,.avi,.rm,.rmvb,.flv,.3gp",
            ".jpg,.jpeg,.png,.gif",
            ".swf",
            ".mobi.epub.azw3",
            ".csv",
            ".map"
    };

    private static String[] downloadContentType = new String[]{
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "application/vnd.ms-excel",
            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
            "text/plain",
            "application/pdf",
            "audio/x-mpeg",
            "application/octet-stream",
            "image/jpeg",
            "application/x-shockwave-flash",
            "application/xhtml+xml,application/xml",
            "application/csv",
            "text/css"
    };
    private static String[] downDisposition = new String[]{
            "attachment",
            "attachment",
            "attachment",
            "attachment",
            "attachment",
            "attachment",
            "attachment",
            "inline",
            "inline",
            "attachment",
            "attachment",
            "attachment",
            "attachment"
    };

    private static MediaType[] mediaTypes = new MediaType[]{
            MediaType.APPLICATION_OCTET_STREAM,
            MediaType.APPLICATION_OCTET_STREAM,
            MediaType.APPLICATION_OCTET_STREAM,
            MediaType.APPLICATION_OCTET_STREAM,
            MediaType.APPLICATION_OCTET_STREAM,
            MediaType.APPLICATION_OCTET_STREAM,
            MediaType.APPLICATION_OCTET_STREAM,
            MediaType.IMAGE_JPEG,
            MediaType.APPLICATION_OCTET_STREAM,
            MediaType.APPLICATION_OCTET_STREAM,
            MediaType.APPLICATION_OCTET_STREAM,
            MediaType.APPLICATION_OCTET_STREAM,
            MediaType.APPLICATION_OCTET_STREAM
    };

    /**
     * 直接根据文件名获取类型
     */
    public static FileType getAttachmentTypeByFileName(String fileName) {
        int suffixIndex = fileName.lastIndexOf(".");
        if (suffixIndex <= 0) {
            return FileType.undefined;
        }
        String suffixString = fileName.substring(suffixIndex);
        return getAttachmentTypeBySuffix(suffixString.toLowerCase());
    }

    /**
     * 包含.而且index不等于0
     */
    public static boolean isContainPointAndNotHead(String fileName) {
        int suffixIndex = fileName.lastIndexOf(".");
        return suffixIndex > 0;
    }

    /**
     * 根据文件后缀获取文件类型
     *
     * @param suffixString
     * @return
     */
    public static FileType getAttachmentTypeBySuffix(String suffixString) {
        int i = 0;
        for (String suffixStr : typeSuffix) {
            if (suffixStr.contains(suffixString)) {
                return FileType.values()[i];
            }
            i++;
        }
        return FileType.undefined;

    }

    /**
     * 根据文件的关键符号获取文件类型
     *
     * @param targetType
     * @return
     */
    public static FileType getAttachmentTypeByTypeString(String targetType) {
        int i = 0;
        for (String typeStr : typeString) {
            if (typeStr.equals(targetType)) {
                return FileType.values()[i];
            }
            i++;
        }
        return FileType.undefined;

    }

    /**
     * 根据文件后缀获取文件的图标icon
     *
     * @param suffixString
     * @return
     */
    public static String getAttachmentIconBySuffix(String suffixString) {
        return getAttachmentTypeBySuffix(suffixString).getTypeIcon();
    }

    public String getTypeIcon() {
        return typeIcon[this.ordinal()];
    }

    public MediaType getTypeMediaType() {
        return mediaTypes[this.ordinal()];
    }

    public String getDisposition() {
        return downDisposition[this.ordinal()];
    }

    public String getTypeString() {
        return typeString[this.ordinal()];
    }

    public String getDownloadContentType() {
        return downloadContentType[this.ordinal()];
    }
}
