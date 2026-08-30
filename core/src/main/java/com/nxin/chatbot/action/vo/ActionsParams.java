package com.nxin.chatbot.action.vo;

import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.Serializable;

/**
 * action 参数对象
 *
 * @author slj
 * @date 2023/09/19 09:08
 **/
@Data
@EqualsAndHashCode(callSuper=false)
@ToString(callSuper = true)
public class ActionsParams extends BaseEntity implements Serializable {

    private static Logger logger = LoggerFactory.getLogger(ActionsParams.class);
    /**
     * ts 时间戳
     */
    long ts = System.currentTimeMillis();

    /**
     * 发送：会话id:生成规则 用户id_业务id_业务类型_组织id
     * 业务类型：
     * 1-公众号
     * 用户id_公众号id_1_组织id
     * 2-搜索
     * 用户id_数字人id_2_组织id
     * 3-
     */
    String sender;

    /**
     * 用户id
     */
    Long boId;
    /**
     * 集团或者单位id
     */
    Long orgId;


    public Long getIndexId(int index) {
        if (StringUtils.isEmpty(sender)) {
            return 0L;
        }
        String[] s = sender.split("_");
        if (index > s.length){
            return 0L;
        }
        String id = s[index];
        if (!StringUtils.isEmpty(id)) {
            try {
                Long l = Long.parseLong(id);
                return l;
            } catch (NumberFormatException e) {
                logger.error("【id转换】 不能转换为Long类型 sender={},index={}", sender, index);
            }
        }
        return 0L;
    }


    /**
     * 2.0获取用户id
     *
     * @return 用户id
     */
    public Long getBoId() {
        if (StringUtils.isEmpty(sender)) {
            return 0L;
        }
        String[] s = sender.split("_");
        String userId = s[0];
        if (!StringUtils.isEmpty(userId)) {
            try {
                Long l = Long.parseLong(userId);
//                logger.info("userId可以成功转换为Long类型");
                return l;
            } catch (NumberFormatException e) {
                logger.error("【用户id转换】userId不能转换为Long类型 userId={}", userId);
            }
        }
        return 0L;
    }

    /**
     * 2.1获取业务id
     *
     * @return 业务id
     */
    public Long getBusinessId() {
        if (StringUtils.isEmpty(sender)) {
            return 0L;
        }
        String[] s = sender.split("_");
        String businessId = s[1];
        if (!StringUtils.isEmpty(businessId)) {
            try {
                Long l = Long.parseLong(businessId);
                return l;
            } catch (NumberFormatException e) {
                logger.error("【业务id转换】不能转换为Long类型 sender={}", sender);
            }
        }
        return 0L;
    }

    /**
     * 2.2 获取组织id
     *
     * @return 用户id
     */
    public Long getOrgId() {
        if (StringUtils.isEmpty(sender)) {
            return 0L;
        }
        String[] s = sender.split("_");
        String orgId = s[3];
        if (!StringUtils.isEmpty(orgId)) {
            try {
                Long l = Long.parseLong(orgId);
//                logger.info("userId可以成功转换为Long类型");
                return l;
            } catch (NumberFormatException e) {
                logger.error("【组织id转换】组织id不能转换为Long类型 orgId={}", orgId);
            }
        }
        return 0L;
    }
}
