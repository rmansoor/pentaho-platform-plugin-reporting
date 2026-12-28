/* SPDX-FileCopyrightText: 2026 CrossWalk Data
 * SPDX-License-Identifier: LicenseRef-CrossWalk-Proprietary */

package org.pentaho.reporting.platform.plugin;

import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

import org.junit.After;
import org.junit.BeforeClass;
import org.junit.Test;
import org.pentaho.platform.util.messages.LocaleHelper;
import org.pentaho.reporting.engine.classic.core.ClassicEngineBoot;
import org.pentaho.reporting.engine.classic.core.parameters.ListParameter;
import org.pentaho.reporting.engine.classic.core.parameters.ParameterContext;
import org.pentaho.reporting.engine.classic.core.parameters.ParameterDefinitionEntry;
import org.pentaho.reporting.engine.classic.core.parameters.ParameterValues;

/**
 * CWBA-1200: the texts of the report parameter panel (the schedule panel and the Run/Preview prompt) are real texts
 * in every language the plugin ships, never a raw "!key!" (a message key that has no text, or a bundle that wasn't
 * found).
 */
public class SystemParameterTextsTest {

  private static final Pattern RAW_KEY = Pattern.compile( "![A-Za-z0-9_.]+!" );
  private static final Locale[] LANGUAGES =
    { Locale.ENGLISH, Locale.GERMAN, new Locale( "es" ), Locale.FRENCH, Locale.CHINESE };

  @BeforeClass
  public static void boot() {
    ClassicEngineBoot.getInstance().start();
  }

  @After
  public void resetLocale() {
    LocaleHelper.setLocale( null );
  }

  @Test
  public void noTextOfTheParameterPanelIsARawMessageKey() throws Exception {
    List<String> raw = new ArrayList<>();
    int texts = 0;
    for ( Locale locale : LANGUAGES ) {
      LocaleHelper.setLocale( locale );
      for ( String text : texts( systemParameters() ) ) {
        texts++;
        if ( RAW_KEY.matcher( text ).find() ) {
          raw.add( locale + ": " + text );
        }
      }
    }
    assertTrue( "the panel has texts to check (" + texts + ")", texts > LANGUAGES.length * 5 );
    assertTrue( "raw message keys in the parameter panel: " + raw, raw.isEmpty() );
  }

  @Test
  public void theOutputTypeIsLabelledInEveryLanguage() throws Exception {
    for ( Locale locale : LANGUAGES ) {
      LocaleHelper.setLocale( locale );
      ParameterDefinitionEntry output = systemParameters().get( SimpleReportingComponent.OUTPUT_TARGET );
      String label = output.getParameterAttribute( "http://reporting.pentaho.org/namespaces/engine/parameter-attributes/core",
        "label", mock( ParameterContext.class ) );
      assertTrue( locale + ": " + label, label != null && !label.isEmpty() && !label.startsWith( "!" ) );
    }
  }

  @SuppressWarnings( "unchecked" )
  private static Map<String, ParameterDefinitionEntry> systemParameters() throws Exception {
    ParameterXmlContentHandler handler = new ParameterXmlContentHandler( mock( ParameterContentGenerator.class ), true );
    Method m = ParameterXmlContentHandler.class.getDeclaredMethod( "getSystemParameter" );
    m.setAccessible( true );
    return (Map<String, ParameterDefinitionEntry>) m.invoke( handler );
  }

  /** Every label, group label and choice text of the parameters. */
  private static List<String> texts( Map<String, ParameterDefinitionEntry> parameters ) throws Exception {
    ParameterContext context = mock( ParameterContext.class );
    List<String> texts = new ArrayList<>();
    for ( ParameterDefinitionEntry p : parameters.values() ) {
      for ( String ns : p.getParameterAttributeNamespaces() ) {
        for ( String name : p.getParameterAttributeNames( ns ) ) {
          String value = p.getParameterAttribute( ns, name, context );
          if ( value != null ) {
            texts.add( value );
          }
        }
      }
      if ( p instanceof ListParameter ) {
        ParameterValues values = ( (ListParameter) p ).getValues( context );
        for ( int i = 0; i < values.getRowCount(); i++ ) {
          Object text = values.getTextValue( i );
          if ( text != null ) {
            texts.add( String.valueOf( text ) );
          }
        }
      }
    }
    return texts;
  }
}
