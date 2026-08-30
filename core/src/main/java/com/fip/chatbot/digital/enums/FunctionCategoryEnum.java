package com.nxin.chatbot.digital.enums;

import com.alibaba.fastjson2.JSONObject;
import lombok.Getter;

import java.util.ArrayList;
import java.util.List;

@Getter
public enum FunctionCategoryEnum {

    TODAY_PIG_NEWS(1, "今日诸事", "today_pig_news", "center"),
    FUNCTION_LIST(2, "数字人技能列表","function_list", "left_bottom"),
    FUNCTION_SQUARE(3, "技能广场","function_square", "left_bottom"),
    AI_BRAIN(4, "AI大脑","ai_brain", "left_bottom"),
    AI_ASK_CENTER(5, "任务中心","ai_ask_center", "left_bottom"),
    NXIN_CLAW(6, "农信Claw","nxin_claw", "left_bottom");

    private final int id;
    private final String name;

    private final String code;

    private final String position;

    FunctionCategoryEnum(int id, String name, String code, String position) {
        this.id = id;
        this.name = name;
        this.code = code;
        this.position = position;
    }


    public static List<JSONObject> getList(){
        List<JSONObject> resultList = new ArrayList<>();
        for (FunctionCategoryEnum value : FunctionCategoryEnum.values()) {
            JSONObject jsonObject = new JSONObject();
            jsonObject.put("id", value.getId());
            jsonObject.put("name", value.getName());
            jsonObject.put("code", value.getCode());
            jsonObject.put("position", value.getPosition());
            resultList.add(jsonObject);
        }
        return resultList;
    }

    public static FunctionCategoryEnum getItemByCode(String code){
        for (FunctionCategoryEnum value : FunctionCategoryEnum.values()) {
            if (value.getCode().equals(code)){
                return value;
            }
        }
        return null;
    }
}
