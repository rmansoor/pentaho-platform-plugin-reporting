/* SPDX-FileCopyrightText: 2026 CrossWalk Data
 * SPDX-License-Identifier: LicenseRef-CrossWalk-Proprietary */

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
  public void aToggleButtonIsOnePillNotAPillInAPill() throws Exception {
    // the prompt wraps each <button> in a div.pentaho-toggle-button: the div is styled, the button inside stays bare
    String css = read( "console-look.css" );
    String inner = rule( css, "div.prompt-panel div.pentaho-toggle-button > button" );
    assertTrue( inner, inner.contains( "background: transparent;" ) );
    assertTrue( inner, inner.contains( "border: 0;" ) );
    assertTrue( rule( css, "div.prompt-panel div.pentaho-toggle-button-down" ).contains( "background: var(--cw-accent);" ) );
  }

  @Test
  public void theToolbarBoxesTakeBothThemeColors() throws Exception {
    // a white box under light text was unreadable in the dark theme
    String box = rule( css(), "#toolbar #row-limit-restrictions .dijitButtonContents" );
    assertTrue( box, box.contains( "color: var(--cw-fg);" ) );
    assertTrue( box, box.contains( "background: var(--cw-surface);" ) );
    assertTrue( rule( css(), "#toolbar .dijitTextBox input" ).contains( "color: var(--cw-fg);" ) );
  }

  private static String css() throws Exception {
    return read( "console-look.css" );
  }

  /** The declarations of the rule whose selector list includes {@code selector}. */
  private static String rule( String css, String selector ) {
    Matcher m = Pattern.compile( "([^{}]*)\\{([^}]*)\\}" ).matcher( css );
    while ( m.find() ) {
      for ( String s : m.group( 1 ).replaceAll( "(?s)/\\*.*?\\*/", "" ).split( "," ) ) {
        if ( s.trim().equals( selector ) ) {
          return m.group( 2 );
        }
      }
    }
    throw new AssertionError( "no rule for " + selector );
  }

  @Test
  public void itsOwnNamesCarryNoOldBrand() throws Exception {
    // the prompt's class names (.pentaho-toggle-button and the like) come with its markup; everything else is ours
    String own = read( "console-look.css" ).replaceAll( "\\.pentaho-[a-z-]+", "" ).toLowerCase( Locale.ROOT );
    assertFalse( own, own.contains( "pentaho" ) );
  }
}
