package com.nishiyu.enderframelib;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;

/** MOD がログに書いた警告とエラーを数える。「1 度だけ記録する」を、書いた行そのもので確かめるため。 */
public final class LoggedLines {
    private LoggedLines() {}

    /** {@code work} の間に書いた警告とエラーの行（例外の中身は入れない）。 */
    public static List<String> during(Runnable work) {
        List<String> lines = Collections.synchronizedList(new ArrayList<>());
        Logger logger = (Logger) LogManager.getLogger(EnderFrameLib.LOGGER.getName());
        AbstractAppender appender = new AbstractAppender("logged-lines", null, null, true, Property.EMPTY_ARRAY) {
            @Override public void append(LogEvent event) {
                if (event.getLevel().isMoreSpecificThan(Level.WARN)) lines.add(event.getMessage().getFormattedMessage());
            }
        };
        appender.start();
        logger.addAppender(appender);
        try {
            work.run();
        } finally {
            logger.removeAppender(appender);
            appender.stop();
        }
        return List.copyOf(lines);
    }
}
