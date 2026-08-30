package com.nxin.chatbot.common.utils;

import com.google.common.base.Preconditions;
import lombok.extern.slf4j.Slf4j;

import java.util.Calendar;
import java.util.Date;
import java.util.Random;

/**
 * @author jinxianglong
 */
@Slf4j
public class OrderCodeFactory {

    public static Long getOrderNo(long userID) {
        Preconditions.checkArgument(userID > 0L, "UserID must be greater than 0");

        String orderPrefix = new StringBuilder()
                .append(System.currentTimeMillis())
                .append(userID)
                .toString();
        int hashCode = orderPrefix.hashCode();

        Calendar calendar = Calendar.getInstance();
        String orderNo = new StringBuffer()
                .append(calendar.get(Calendar.MONTH) + 1)
                .append(calendar.get(Calendar.DAY_OF_MONTH))
                .append(hashCode < 0 ? "0" + (-hashCode) : hashCode)
                .toString();
        return Long.parseLong(orderNo);
    }

    public static Long getOrderNo() {
        String yyyyMMddHHmmss = DateTimeUtils.dateFormat(new Date(), "yyyyMMddHHmmss");
        yyyyMMddHHmmss += String.format("%04d", new Random().nextInt(9999));
        return Long.parseLong(yyyyMMddHHmmss);
    }

    public static void main(String[] args) throws InterruptedException {
        for (int i = 0; i < 100; i++) {
            log.info("{}", getOrderNo());
        }
    }
}
