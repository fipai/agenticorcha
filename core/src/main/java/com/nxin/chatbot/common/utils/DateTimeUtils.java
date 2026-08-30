package com.nxin.chatbot.common.utils;

import com.google.common.collect.Lists;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.mapstruct.Named;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.regex.Pattern;

/**
 * 日期时间工具类
 *
 * @author Tiny
 * @since 2019-09-11
 */
@SuppressWarnings({"WeakerAccess", "unused"})
@Slf4j
public class DateTimeUtils {

    /**
     * Hours per day.
     */
    public static final int HOURS_PER_DAY = 24;
    /**
     * Minutes per hour.
     */
    public static final int MINUTES_PER_HOUR = 60;
    /**
     * Seconds per minute.
     */
    public static final int SECONDS_PER_MINUTE = 60;
    /**
     * Millisecond per Seconds.
     */
    public static final int MILLS_PRE_SECONDS = 1000;

    /**
     * 1分钟的毫秒数
     */
    public static final long MILLS_PRE_MINUTE = SECONDS_PER_MINUTE * MILLS_PRE_SECONDS;

    /**
     * 1小时的毫秒数
     */
    public static final long MILLS_PRE_HOUR = MILLS_PRE_MINUTE * MINUTES_PER_HOUR;

    public static String[] WEEKDAYS = {"星期日", "星期一", "星期二", "星期三", "星期四", "星期五", "星期六"};

    public static final String TODAY_TAG = "今天";

    public static final String TOMORROW_TAG = "明天";

    public static final String DAY_TAG = "天";

    public static final Integer DAY_TO_HOUR = 24;

    public static final String HOUR_TAG = "小时";

    public static final Integer HOUR_TO_MINUTE = 60;

    public static final String MINUTE_TAG = "分钟";

    public static final String SPLIT_TAG = ":";

    public static final String DEFAULT_DAY_FORMAT = "yyyy-MM-dd";
    public static final String DEFAULT_TIME_FORMAT = "HH:mm:ss";
    public static final String DEFAULT_DATE_TIME_FORMAT = "yyyy-MM-dd HH:mm:ss";

    public static final String DATE_TIME_FORMAT = "yyyyMMddHHmm";
    public static final String DATE_TIME_MILLI_FORMAT = "yyyyMMddHHmmssSSS";

    /**
     * 将localTime按照一定的格式转换成String
     */
    public static String localTimeFormat(LocalTime localTime, String pattern) {
        return localTime.format(DateTimeFormatter.ofPattern(pattern));
    }

    /**
     * 将localDate按照一定的格式转换成String
     */
    public static String localDateFormat(LocalDate localDate, String pattern) {
        return localDate.format(DateTimeFormatter.ofPattern(pattern));
    }

    /**
     * 将localDateTime按照一定的格式转换成String
     */
    public static String localDateTimeFormat(LocalDateTime localDateTime, String pattern) {
        return localDateTime.format(DateTimeFormatter.ofPattern(pattern));
    }

    /**
     * 将String按照pattern转换成LocalTime
     */
    public static LocalTime localTimeParse(String time, String pattern) {
        return LocalTime.parse(time, DateTimeFormatter.ofPattern(pattern));
    }

    /**
     * 将String按照pattern转换成LocalDate
     */
    public static LocalDate localDateParse(String time, String pattern) {
        return LocalDate.parse(time, DateTimeFormatter.ofPattern(pattern));
    }

    /**
     * 将String 按照pattern 转换成LocalDateTime
     */
    public static LocalDateTime localDateTimeParse(String time, String pattern) {
        return LocalDateTime.parse(time, DateTimeFormatter.ofPattern(pattern));
    }

    /**
     * 将String转换成Date
     */
    public static Date dateParse(String time, String pattern) {
        return DateTimeUtils.localDateTimeToDate(DateTimeUtils.localDateTimeParse(time, pattern));
    }

    /**
     * 将String转换成Date yyyy-MM-dd
     */
    public static Date dateParse(String time) {
        return DateTimeUtils.localDateToDate(
                DateTimeUtils.localDateParse(time, DEFAULT_DAY_FORMAT));
    }

    /**
     * 将date转换成String
     */
    public static String dateFormat(Date date, String pattern) {
        if (date == null) {
            return StringUtils.EMPTY;
        }
        return DateTimeUtils.localDateTimeFormat(DateTimeUtils.dateToLocalDateTime(date),
                StringUtils.isBlank(pattern) ? DEFAULT_DATE_TIME_FORMAT : pattern);
    }

    @Named("dateFormat")
    public static String dateFormat(Date date) {
        if (date == null) {
            return StringUtils.EMPTY;
        }
        return DateTimeUtils.localDateTimeFormat(DateTimeUtils.dateToLocalDateTime(date),
                DEFAULT_DATE_TIME_FORMAT);
    }

    public static String currentDateFormat(String pattern) {
        return DateTimeUtils.localDateTimeFormat(LocalDateTime.now(), pattern);
    }

    /**
     * 将LocalDate转换成Date
     */
    public static Date localDateToDate(LocalDate localDate) {
        ZoneId zoneId = ZoneId.systemDefault();
        ZonedDateTime zdt = localDate.atStartOfDay(zoneId);
        return Date.from(zdt.toInstant());
    }

    /**
     * 是否是 yyyy-MM-dd 日期格式 校验
     *
     * @param date 日期
     * @return boolean
     */
    public static boolean isDateFormat(String date) {
        if (StringUtils.isBlank(date)) {
            return false;
        }
        String regexp = "[0-9]{4}-[0-9]{2}-[0-9]{2}";
        return Pattern.compile(regexp).matcher(date).matches();
    }

    public static boolean isDate(String time) {
        SimpleDateFormat sdf = new SimpleDateFormat(DEFAULT_DAY_FORMAT);
        sdf.setLenient(false);
        boolean b = true;
        try {
            sdf.parse(time);
        } catch (ParseException e) {
            b = false;
        }
        return b;
    }

    /**
     * 将LocalDateTime转换成Date
     */
    public static Date localDateTimeToDate(LocalDateTime localDateTime) {
        ZoneId zoneId = ZoneId.systemDefault();
        ZonedDateTime zdt = localDateTime.atZone(zoneId);
        return Date.from(zdt.toInstant());
    }

    /**
     * 将Date转换成LocalDate atZone()方法返回在指定时区从此Instant生成的ZonedDateTime。
     */
    public static LocalDate dateToLocalDate(Date date) {
        Instant instant = date.toInstant();
        ZoneId zoneId = ZoneId.systemDefault();
        return instant.atZone(zoneId).toLocalDate();
    }

    /**
     * 将Date转换成LocalDateTime atZone()方法返回在指定时区从此Instant生成的ZonedDateTime。
     */
    public static LocalDateTime dateToLocalDateTime(Date date) {
        Instant instant = date.toInstant();
        ZoneId zoneId = ZoneId.systemDefault();
        return instant.atZone(zoneId).toLocalDateTime();
    }

    /**
     * 将Date转换成LocalTime atZone()方法返回在指定时区从此Instant生成的ZonedTime。
     */
    public static LocalTime dateToLocalTime(Date date) {
        Instant instant = date.toInstant();
        ZoneId zoneId = ZoneId.systemDefault();
        return instant.atZone(zoneId).toLocalTime();
    }

    /**
     * 计算两个LocalTime 之间的毫秒数
     */
    public static Long minusToMillsLocalTime(LocalTime time1, LocalTime time2) {
        return Duration.between(time1, time2).toMillis();
    }

    /**
     * 计算两个LocalDate 之间的毫秒数
     */
    public static Long minusToMillsLocalDate(LocalDate time1, LocalDate time2) {
        return Duration.between(time1, time2).toMillis();
    }

    /**
     * 计算两个LocalDateTime之间的毫秒数
     */
    public static Long minusToMillsLocalDateTime(LocalDateTime time1, LocalDateTime time2) {
        return Duration.between(time1, time2).toMillis();
    }

    /**
     * 计算两个LocalDate之间的Period
     */
    public static Period periodLocalDate(LocalDate time1, LocalDate time2) {
        return Period.between(time1, time2);
    }

    /**
     * 计算两个Date之间的Period
     */
    public static Long minusToMillsDate(Date time1, Date time2) {
        return minusToMillsLocalDateTime(dateToLocalDateTime(time1), dateToLocalDateTime(time2));
    }

    /**
     * 时长转为00:00:00
     *
     * @param secondDuration 视频时长，单位：秒
     * @return 时间
     */
    public static String durationFormat(long secondDuration) {
        long duration = secondDuration * MILLS_PRE_SECONDS;
        int hours = (int) (duration / MILLS_PRE_HOUR);
        duration -= hours * MILLS_PRE_HOUR;
        int minutes = (int) (duration / MILLS_PRE_MINUTE);
        duration -= minutes * MILLS_PRE_MINUTE;
        int second = (int) (duration / MILLS_PRE_SECONDS);
        if (hours == 0) {
            return String.format("%02d:%02d", minutes, second);
        }
        return String.format("%02d:%02d:%02d", hours, minutes, second);
    }

    /**
     * 计算两个Date之间的Period
     */
    public static Period periodDate(Date date1, Date date2) {
        return periodLocalDate(dateToLocalDate(date1), dateToLocalDate(date2));
    }

    /**
     * 星期几
     */
    public static Integer getWeekIndex(Date date) {
        Calendar cal = Calendar.getInstance();
        cal.setTime(date);
        int w = cal.get(Calendar.DAY_OF_WEEK) - 1;
        if (w < 0) {
            w = 0;
        }
        return w;
    }

    /**
     * 星期几
     */
    public static String getWeekName(Date date) {
        return WEEKDAYS[getWeekIndex(date)];
    }

    /**
     * 星期几
     */
    public static String getWeekName(LocalDate date) {
        int index = date.getDayOfWeek().getValue();
        if (index == WEEKDAYS.length) {
            index = 0;
        }
        return WEEKDAYS[index];
    }


    /**
     * 返回日期的字符串格式 yyyyMMdd
     *
     * @param date 日期
     */
    public static String getStringDate(Date date) {
        if (date == null) {
            throw new IllegalArgumentException("日期不能是空!");
        }
        else {
            SimpleDateFormat sf = new SimpleDateFormat("yyyyMMdd");
            return sf.format(date);
        }
    }


    /**
     * 根据TimeUnit增加指定日期的的时间
     *
     * @param date     要增加的日期
     * @param timeUnit 增加的日历字段（只能取 DAYS 到 MILLISECONDS 之间的枚举，否则报错）
     * @param value    增加的值(当值为负数时表示减少)
     */
    public static Date add(Date date, TimeUnit timeUnit, int value) {
        Calendar cal = Calendar.getInstance();
        cal.setTime(date);
        cal.add(calField(timeUnit), value);
        return cal.getTime();
    }

    /**
     * 获取当天时间 第二天凌晨的时间
     */
    public static Long getSecondsNextEarlyMorning() {
        Calendar cal = Calendar.getInstance();
        cal.add(Calendar.DAY_OF_YEAR, 1);
        // 改成这样就好了
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.MILLISECOND, 0);
        return cal.getTimeInMillis();
    }

    public static boolean isBetweenStartTimeAndEndTime(LocalTime targetTime, LocalTime startTime,
                                                       LocalTime endTime) {
        return targetTime.compareTo(startTime) > 0 && targetTime.compareTo(endTime) < 1;
    }

    public static Date parseLocalTimeToToday(LocalTime localTime) {
        return parseLocalTime(new Date(), localTime);
    }

    public static Date parseLocalTime(Date date, LocalTime localTime) {
        String today = dateFormat(date, DEFAULT_DAY_FORMAT);
        String time = localTimeFormat(localTime, DEFAULT_TIME_FORMAT);
        return dateParse(String.format("%s %s", today, time), DEFAULT_DATE_TIME_FORMAT);
    }

    public static Date parseNullLocalTime(Date date, LocalTime localTime) {
        String today = dateFormat(date, DEFAULT_DAY_FORMAT);
        String time = "00:00:00";
        if (Objects.nonNull(localTime)) {
            time = localTimeFormat(localTime, DEFAULT_TIME_FORMAT);
        }
        return dateParse(String.format("%s %s", today, time), DEFAULT_DATE_TIME_FORMAT);
    }

    public enum TimeUnit {
        YEAR, MONTH, WEEK_OF_YEAR, WEEK_OF_MONTH, DAYS, DAY_OF_MONTH, HOURS, MINUTES, SECONDS, MILLISECONDS
    }

    private static int calField(TimeUnit timeUnit) {
        int field = 0;
        if (timeUnit == TimeUnit.YEAR) {
            field = Calendar.YEAR;
        }
        else if (timeUnit == TimeUnit.MONTH) {
            field = Calendar.MONTH;
        }
        else if (timeUnit == TimeUnit.WEEK_OF_YEAR) {
            field = Calendar.WEEK_OF_YEAR;
        }
        else if (timeUnit == TimeUnit.WEEK_OF_MONTH) {
            field = Calendar.WEEK_OF_MONTH;
        }
        else if (timeUnit == TimeUnit.DAYS) {
            field = Calendar.DAY_OF_YEAR;
        }
        else if (timeUnit == TimeUnit.DAY_OF_MONTH) {
            field = Calendar.DAY_OF_MONTH;
        }
        else if (timeUnit == TimeUnit.HOURS) {
            field = Calendar.HOUR_OF_DAY;
        }
        else if (timeUnit == TimeUnit.MINUTES) {
            field = Calendar.MINUTE;
        }
        else if (timeUnit == TimeUnit.SECONDS) {
            field = Calendar.SECOND;
        }
        else if (timeUnit == TimeUnit.MILLISECONDS) {
            field = Calendar.MILLISECOND;
        }
        else {
            throw new RuntimeException("timeUnit error");
        }
        return field;
    }

    public static String getStartAndEndTime(Date startTime, Date endTime) {
        // 2020-02-03 10:00~12:00
        String date = dateFormat(startTime, DEFAULT_DAY_FORMAT);
        String start = dateFormat(startTime, "HH:mm");
        if (endTime == null) {
            return date + " " + start;
        }
        String end = dateFormat(endTime, "HH:mm");
        return date + " " + start + "~" + end;
    }

    public static List<String> listAllDays(Date startTime, Date endTime) {
        List<String> days = Lists.newArrayList();
        Calendar calendar = Calendar.getInstance();
        calendar.setTime(startTime);

        days.add(dateFormat(startTime, DEFAULT_DAY_FORMAT));
        while (true) {
            calendar.set(Calendar.DAY_OF_YEAR, calendar.get(Calendar.DAY_OF_YEAR) + 1);
            if (calendar.getTime().after(endTime)) {
                break;
            }
            days.add(dateFormat(calendar.getTime(), DEFAULT_DAY_FORMAT));
        }

        return days;
    }

    public static boolean isToday(Date target) {
        return dateFormat(target, DEFAULT_DAY_FORMAT).equals(
                dateFormat(new Date(), DEFAULT_DAY_FORMAT));
    }

    /**
     * 获取指定天数后的零点时间
     *
     * @param days 天数
     * @return 零点时间
     */
    public static Date getEarlyMorningTime(Integer days) {
        LocalDate localDate = LocalDate.now();
        localDate = localDate.plusDays(days);
        LocalDateTime dateTime = LocalDateTime.of(localDate.getYear(), localDate.getMonth(),
                localDate.getDayOfMonth(), 0, 0, 0);

        return localDateTimeToDate(dateTime);
    }

    /**
     * 连续时间戳集合
     *
     * @param startTime 开始时间
     * @param endTime   结束时间
     * @return 如果开始时间在当前以后, 返回整个时间段; 否则返回当天到结束时间段
     */
    public static List<Long> findDates(Date startTime, Date endTime) {
        List<Long> allDate = new ArrayList<>();
        Calendar calBegin = Calendar.getInstance();
        calBegin.setTime(startTime);
        // 今天时间戳
        long theDay = Calendar.getInstance().getTime().getTime();
        while (endTime.after(calBegin.getTime())) {
            // 加一天
            calBegin.add(Calendar.DAY_OF_MONTH, 1);
            if (calBegin.getTime().getTime() > theDay) {
                allDate.add(calBegin.getTime().getTime() / 1000);
            }
        }
        return allDate;
    }

    /**
     * 由出生日期获得年龄
     *
     * @return age 年龄
     */
    public static long getAge(String birthday) throws ParseException {
        Date today = new Date();//创建日期对象
        SimpleDateFormat bDate = new SimpleDateFormat("yyyyMMdd");//创建日期格式化
        long a = bDate.parse(birthday).getTime();//将输入值转换日期对象，进行格式化，并获取毫秒值
        long b = today.getTime();//获取当天时间毫秒值
        long c = b - a;//计算毫秒时间差
        return c / 1000 / 60 / 60 / 24 / 365;
    }

    /**
     * 由出生日期获得年龄
     *
     * @return age 年龄
     */
    public static long getAge(Date birthday) {
        Date today = new Date();
        long a = birthday.getTime();
        //获取当天时间毫秒值
        long b = today.getTime();
        //计算毫秒时间差
        long c = b - a;
        return c / 1000 / 60 / 60 / 24 / 365;
    }


    /**
     * 增减天数，获取日期（过去或未来第几天）
     *
     * @param past 增减天数
     */
    public static Date getPastDate(int past) {
        return getPastDate(past, null);
    }

    /**
     * 当前时间减去多少月
     * @return
     */
    public static String minusMonths(int minus, DateTimeFormatter formatter) {
        LocalDate currentDate = LocalDate.now();
        LocalDate previousMonthDate = currentDate.minusMonths(minus);
        return previousMonthDate.format(formatter);
    }

    /**
     * 增减天数，获取日期（过去或未来第几天）
     *
     * @param past  增减天数
     * @param start 当天的开始时间(00:00:00)或结束时间(23:59:59)
     */
    public static Date getPastDate(int past, Boolean start) {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.DAY_OF_YEAR, c.get(Calendar.DAY_OF_YEAR) + past);
        if (Objects.isNull(start)) {
            return c.getTime();
        }
        if (start) {
            c.set(Calendar.HOUR_OF_DAY, 0);
            c.set(Calendar.MINUTE, 0);
            c.set(Calendar.SECOND, 0);
            c.set(Calendar.MILLISECOND, 0);
        }
        else {
            c.set(Calendar.HOUR_OF_DAY, 23);
            c.set(Calendar.MINUTE, 59);
            c.set(Calendar.SECOND, 59);
            c.set(Calendar.MILLISECOND, 999);
        }
        return c.getTime();
    }


    /**
     * 获取指定时间的那天 00:00:00.000 的时间
     *
     * @param millis 毫秒数
     */
    public static long dayBegin(final long millis) {
        Calendar c = Calendar.getInstance();
        c.setTime(new Date(millis));
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTime().getTime();
    }

    /**
     * 获取指定时间的那天 23:59:59.999 的时间
     *
     * @param millis 毫秒数
     */
    public static long dayEnd(final long millis) {
        Calendar c = Calendar.getInstance();
        c.setTime(new Date(millis));
        c.set(Calendar.HOUR_OF_DAY, 23);
        c.set(Calendar.MINUTE, 59);
        c.set(Calendar.SECOND, 59);
        c.set(Calendar.MILLISECOND, 999);
        return c.getTime().getTime();
    }

    /**
     * 获取指定时间的那天 23:59:59.999 的时间
     *
     * @param target 指定时间
     */
    public static Date dayEndDate(final long target) {
        Calendar c = Calendar.getInstance();
        c.setTime(new Date(target));
        c.set(Calendar.MINUTE, 59);
        c.set(Calendar.HOUR_OF_DAY, 23);
        c.set(Calendar.SECOND, 59);
//        c.set(Calendar.MILLISECOND, 999);
        return c.getTime();
    }

    /**
     * 根据分钟获取汉字字符串表示的时间长度
     *
     * @param minute 单位：分钟
     */
    public static String durationFromMinute(long minute) {
        StringBuilder builder = new StringBuilder();
        if (minute >= HOUR_TO_MINUTE) {
            int hours = (int) (minute / HOUR_TO_MINUTE);

            if (hours >= DAY_TO_HOUR) {
                builder.append((int) (hours / DAY_TO_HOUR)).append(HOUR_TAG);
            }

            builder.append(hours % DAY_TO_HOUR).append(HOUR_TAG);
        }
        builder.append(minute % HOUR_TO_MINUTE).append(MINUTE_TAG);

        return builder.toString();
    }

    /**
     * 根据分钟获取汉字字符串表示的时间长度
     */
    public static String durationBetween(Date before, Date after) {
        if (Objects.isNull(before) || Objects.isNull(after)) {
            return StringUtils.EMPTY;
        }

        StringBuilder builder = new StringBuilder();

        int duration = Math.round(Math.abs(after.getTime() - before.getTime()) / MILLS_PRE_SECONDS);

        if (duration >= SECONDS_PER_MINUTE) {
            int minute = (int) (duration / SECONDS_PER_MINUTE);

            if (minute >= MINUTES_PER_HOUR) {
                int hour = (int) (duration / MINUTES_PER_HOUR);
                builder.append(hour).append(SPLIT_TAG);
            }
            else {
                builder.append("00").append(SPLIT_TAG);
            }

            builder.append(minute % MINUTES_PER_HOUR).append(SPLIT_TAG);
        }
        builder.append(duration % SECONDS_PER_MINUTE);

        return builder.toString();
    }

    /**
     * 获取现在到明天的间隔(秒)
     * @return
     */
    public static long getTomorrowStartGapSecond() {
        Date currentTime = new Date();
        // 获取当前日期
        //从一个 Instant和区域ID获得 LocalDateTime实例
        LocalDateTime localDateTime = LocalDateTime
                .ofInstant(currentTime.toInstant(), ZoneId.systemDefault());
        //获取第第二天零点时刻的实例
        LocalDateTime tomorrowTime = LocalDateTime
                .ofInstant(currentTime.toInstant(), ZoneId.systemDefault())
                .plusDays(1).withHour(0).withMinute(0).withSecond(0).withNano(0);
        // ChronoUnit日期枚举类,between方法计算两个时间对象之间的时间量
        return ChronoUnit.SECONDS.between(localDateTime, tomorrowTime);
    }

    /**
     * 获取多少天前的凌晨
     * @param minus
     * @return
     */
    public static Date getMinusDaysZero(int minus){
        ZonedDateTime zonedDateTime = LocalDate.now().minusDays(minus).atStartOfDay().atZone(ZoneId.systemDefault());
        return Date.from(zonedDateTime.toInstant());
    }

    public static Long getMillisecondTimestamp(String dateStr) {
        SimpleDateFormat sdf = new SimpleDateFormat(DEFAULT_DATE_TIME_FORMAT);
        Date date; // 将字符串解析为Date对象
        try {
            date = sdf.parse(dateStr);
            return date.getTime();
        } catch (ParseException e) {
           log.error("getMillisecondTimestamp() error", e);
        }
        return null;
    }

    /**
     * 增加年数
     * @param addYears
     * @return
     */
    public static Date addYears(int addYears) {
        // 获取当前时间并加100年
        LocalDateTime in100Years = LocalDateTime.now().plusYears(addYears);
        // 转换为Date对象
        return Date.from(in100Years.atZone(ZoneId.systemDefault()).toInstant());
    }
}
