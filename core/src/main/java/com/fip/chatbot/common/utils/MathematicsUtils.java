package com.nxin.chatbot.common.utils;

import java.math.BigDecimal;
import java.text.DecimalFormat;

/**
 * @author sunlingjun
 */
public class MathematicsUtils {

    /**
     * 获取随机+ - * % 运算符
     */
    public static String getOp() {
        int s = (int) (Math.random() * 4);
        String string = "";
        switch (s) {
            case 0:
                string = "+";
                break;
            case 1:
                string = "-";
                break;
            case 2:
                string = "*";
                break;
            case 3:
                string = "/";
                break;
        }
        return string;
    }

    /**
     * 随机计算+ - * /答案
     * type 1 : +
     * 2 :  + -
     * 3 :  + - *
     * 4 :  + - * /
     */
    public static BigDecimal jisuan(double a, double b, int type) {
        int s = (int) (Math.random() * type);
        double sum = 0;
        switch (s) {
            case 0:
                sum = a + b;
                break;
            case 1:
                sum = a - b;
                break;
            case 2:
                sum = a * b;
                break;
            case 3:
                sum = a / b;
                break;
        }
        DecimalFormat df = new DecimalFormat("#.000000");
        String str = df.format(sum);
        return new BigDecimal(str);
    }
}
