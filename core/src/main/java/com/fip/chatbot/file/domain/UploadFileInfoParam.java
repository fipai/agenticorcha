package com.nxin.chatbot.file.domain;

import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serializable;

/**
 * 上传文件
 * upload_file_info
 */
@EqualsAndHashCode(callSuper = true)
@Data
public class UploadFileInfoParam extends  UploadFileInfo implements Serializable {

}