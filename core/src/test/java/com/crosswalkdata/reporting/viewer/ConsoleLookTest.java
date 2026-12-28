/* Copyright (c) 2026 CrossWalk Data. All rights reserved. */
package com.crosswalkdata.reporting.viewer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.Test;

/**
 * CWBA-1201: the report parameter panel takes the console's look from its own stylesheet, console-look.css, in place
 * of the old theme, which no longer loads in the viewer page.
 */
public class ConsoleLookTest {

  private static final Path DIR = Paths.get( "src/main/javascript/reportviewer" );

  private static String read( String name ) throws Exception {
    Path file = DIR.resolve( name );
    assertTrue( "run from the core module: " + file.toAbsolutePath(), Files.exists( file ) );
    return new String( Files.readAllBytes( file ), StandardCharsets.UTF_8 );
  }

  @Test
  public void theViewerPageLinksTheConsoleLookLast() throws Exception {
    List<String> sheets = new ArrayList<>();
    Matcher m = Pattern.compile( "<link rel=\"stylesheet\" href=\"([^\"]+)\"" ).matcher( read( "report.html" ) );
    while ( m.find() ) {
      sheets.add( m.group( 1 ) );
    }
    assertFalse( sheets.isEmpty() );
    // last, so its rules win over the prompt's and the viewer's own
    assertEquals( "../../../content/reporting/reportviewer/console-look.css", sheets.get( sheets.size() - 1 ) );
  }

  @Test
  public void theStylesheetUsesTheConsoleTokensInLightAndDark() throws Exception {
    String css = read( "console-look.css" );
    assertTrue( css.contains( "--cw-accent: #3451d1;" ) );          // the console's light accent
    assertTrue( css.contains( "--cw-accent: #7c93ff;" ) );          // and its dark one
    assertTrue( css.contains( "prefers-color-scheme: dark" ) );
    assertTrue( css.contains( ":root[data-theme=\"dark\"]" ) );
    assertFalse( "no fixed widths: longer languages wrap", css.matches( "(?s).*[^-]width:\\s*\\d+px.*" ) );
  }

  @Test
  public void itsOwnNamesCarryNoOldBrand() throws Exception {
    // the prompt's class names (.pentaho-toggle-button and the like) come with its markup; everything else is ours
    String own = read( "console-look.css" ).replaceAll( "\\.pentaho-[a-z-]+", "" ).toLowerCase( Locale.ROOT );
    assertFalse( own, own.contains( "pentaho" ) );
  }
}
