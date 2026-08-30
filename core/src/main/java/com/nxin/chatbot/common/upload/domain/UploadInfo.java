package com.nxin.chatbot.common.upload.domain;

import lombok.Data;

@Data
public class UploadInfo {

    public String fileName;
    public String status;
    public String url;
    public String location;
    public String key;
    public String hash;
    public String bucket;
    public String fileType;
    public long fsize;
}