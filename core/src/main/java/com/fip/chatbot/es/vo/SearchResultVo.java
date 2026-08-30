package com.nxin.chatbot.es.vo;

import lombok.Data;

/**
 * @author jinxianglong
 */
@Data
public class SearchResultVo {

     private Integer actionType;

     private Long id;

     private String title;

     private DocInfo content;
}
