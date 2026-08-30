package com.nxin.chatbot.user.utils;

import com.nxin.chatbot.digital.domain.Command;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.digital.domain.DigitalHumanCommandGroup;
import com.nxin.chatbot.digital.vo.CommandVo;
import com.nxin.chatbot.user.vo.UserCardConfigVo;
import com.nxin.common.utils.ColorUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.util.CollectionUtils;

import java.util.List;
import java.util.stream.Collectors;

/**
 * @Description: card 配置工具类
 * @Author: wenyongyuan
 * @Date: 2025/5/8
 **/
@Slf4j
public class CardConfigUtil {
    /**
     * 组装command类型的card
     * @param value
     * @param sort
     * @param userSelected
     * @return
     */
    public static UserCardConfigVo assembleCommandCardVoItem(DigitalHumanCommandGroup digitalHumanCommandGroup, List<CommandVo> value, Integer sort,  boolean userSelected, Integer groupPropertyType) {
        if (CollectionUtils.isEmpty(value)){
          log.warn("value 为空");
          return null;
        }
        if (groupPropertyType == null){
            groupPropertyType = 1;
        }
        UserCardConfigVo configVo = new UserCardConfigVo();
        String description = value.stream().map(Command::getName).collect(Collectors.joining("、"));
        configVo.setName(digitalHumanCommandGroup.getName());
        configVo.setRendererType(digitalHumanCommandGroup.getRendererType());
        configVo.setFontsColor(ColorUtils.rgbaToHex(digitalHumanCommandGroup.getFontsColor()));
        configVo.setBackgroundColor(ColorUtils.rgbaToHex(digitalHumanCommandGroup.getBackgroundColor()));
        configVo.setData(value);
        configVo.setSort(sort);
        configVo.setUserSelected(userSelected);
        configVo.setDescription(description);
        configVo.setCardType(groupPropertyType);
        configVo.setBusinessId(digitalHumanCommandGroup.getGroupId());
        configVo.setIconUrl(digitalHumanCommandGroup.getIconUrl());
        return configVo;
    }


    /**
     * 组装附属数字人card
     * @param allAffiliateList
     * @param sort
     * @param userSelected
     * @return
     */
    public static UserCardConfigVo assembleAffiliateCardVoItem(DigitalHumanCommandGroup digitalHumanCommandGroup, List<DigitalHuman> allAffiliateList, int sort, boolean userSelected) {
        if (CollectionUtils.isEmpty(allAffiliateList)){
            return null;
        }
        String description = allAffiliateList.stream().map(DigitalHuman::getName).collect(Collectors.joining("、"));
        UserCardConfigVo configVo = new UserCardConfigVo();
        configVo.setName(digitalHumanCommandGroup.getName());
        configVo.setRendererType(0);
        configVo.setFontsColor(ColorUtils.rgbaToHex(digitalHumanCommandGroup.getFontsColor()));
        configVo.setBackgroundColor(ColorUtils.rgbaToHex(digitalHumanCommandGroup.getBackgroundColor()));
        configVo.setData(allAffiliateList);
        configVo.setSort(sort);
        configVo.setUserSelected(userSelected);
        configVo.setDescription(description);
        configVo.setCardType(2);
        configVo.setIconUrl(digitalHumanCommandGroup.getIconUrl());
        configVo.setBusinessId(digitalHumanCommandGroup.getGroupId());
        return configVo;
    }
}
