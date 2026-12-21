package com.termux.app.launcher.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import com.termux.app.launcher.drawer.AppDrawerCategoryList;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.StringReader;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class LauncherCategoryEditsTest {

    @Rule public TemporaryFolder folder = new TemporaryFolder();

    @Test public void deletingACategoryDropsItsSectionUnderAnyNameAndKeepsTheRest() throws Exception {
        File file = folder.newFile("app-categories.conf");
        LinkedHashMap<String, List<String>> sections = new LinkedHashMap<>();
        for (Map.Entry<String, List<String>> section : LauncherCategoryFile.parse(new StringReader(
                "[Kuwait services]\nkw.gov.sahel\n[kuwait_services]\ncom.zainkw.zain\n[finance]\ncom.ofss.gbkprodret\n"))
                .sections().entrySet())
            sections.put(section.getKey(), section.getValue());
        LauncherCategoryFile.of(sections).write(file);
        AppDrawerCategoryList list = AppDrawerCategoryList.defaults()
            .withCategory("Kuwait services", null, null).list;

        LauncherCategoryEdits.dropSection(file, "kuwait_services", list);

        LauncherCategoryFile after = LauncherCategoryFile.parse(file);
        assertNull(after.categoryForPackage("kw.gov.sahel"));
        assertNull(after.categoryForPackage("com.zainkw.zain"));
        assertEquals("finance", after.categoryForPackage("com.ofss.gbkprodret"));
    }
}
