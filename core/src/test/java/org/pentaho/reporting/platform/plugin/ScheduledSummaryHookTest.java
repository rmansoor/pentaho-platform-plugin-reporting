/* SPDX-FileCopyrightText: 2026 CrossWalk Data
 * SPDX-License-Identifier: LicenseRef-CrossWalk-Proprietary */

package org.pentaho.reporting.platform.plugin;

import org.junit.After;
import org.junit.Test;
import org.pentaho.platform.api.engine.IPluginManager;
import org.pentaho.platform.engine.core.system.PentahoSystem;
import org.pentaho.reporting.engine.classic.core.MasterReport;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** CWBA-1017: the scheduled summary hook only ever adds a line to the email, and never stops a report. */
public class ScheduledSummaryHookTest {

  private final List<Map<String, Object>> calls = new ArrayList<>();

  @After
  public void tearDown() {
    PentahoSystem.clearObjectFactory();
  }

  /** The hook only passes the report through, so no booted engine is needed. */
  private static MasterReport report() {
    return mock( MasterReport.class );
  }

  private static Map<String, Object> scheduled() {
    Map<String, Object> p = new HashMap<>();
    p.put( "lineage-id", "L1" );
    p.put( ScheduledSummaryHook.EMAIL_MESSAGE, "Here is the report." );
    return p;
  }

  private Function<Map<String, Object>, Map<String, Object>> studio( Map<String, Object> before, Map<String, Object> after ) {
    return in -> {
      calls.add( in );
      return "before".equals( in.get( "phase" ) ) ? before : after;
    };
  }

  private ScheduledSummaryHook hook( Function<Map<String, Object>, Map<String, Object>> f ) {
    return new ScheduledSummaryHook( () -> f, 1000, 1000 );
  }

  @Test
  public void putsStudiosLineInTheEmail() {
    MasterReport report = report();
    Map<String, Object> params = scheduled();
    ScheduledSummaryHook h = hook( studio( Map.of( "run", "R", "skipped", "Summary skipped: x" ), Map.of( "email", "Summary written by the AI assistant: Sales rose." ) ) );
    h.before( report, params );
    h.after( params, true );
    assertEquals( "Here is the report.\n\nSummary written by the AI assistant: Sales rose.", params.get( ScheduledSummaryHook.EMAIL_MESSAGE ) );
    assertSame( report, calls.get( 0 ).get( "report" ) );
    assertSame( params, calls.get( 0 ).get( "params" ) );
    assertEquals( "R", calls.get( 1 ).get( "run" ) );
    assertEquals( Boolean.TRUE, calls.get( 1 ).get( "ok" ) );
  }

  @Test
  public void nothingForARunByHandOrASchedulesNotOptedIn() {
    Map<String, Object> byHand = new HashMap<>();
    ScheduledSummaryHook h = hook( studio( Map.of( "run", "R" ), Map.of( "email", "x" ) ) );
    h.before( report(), byHand );
    h.after( byHand, true );
    assertTrue( calls.isEmpty() );
    assertFalse( byHand.containsKey( ScheduledSummaryHook.EMAIL_MESSAGE ) );

    Map<String, Object> params = scheduled();
    ScheduledSummaryHook notIn = hook( studio( null, Map.of( "email", "x" ) ) );
    notIn.before( report(), params );
    notIn.after( params, true );
    assertEquals( 1, calls.size() );
    assertEquals( "Here is the report.", params.get( ScheduledSummaryHook.EMAIL_MESSAGE ) );

    Map<String, Object> none = scheduled();
    ScheduledSummaryHook absent = new ScheduledSummaryHook( () -> null, 1000, 1000 );
    absent.before( report(), none );
    absent.after( none, true );
    assertEquals( "Here is the report.", none.get( ScheduledSummaryHook.EMAIL_MESSAGE ) );
  }

  @Test
  public void aFailingOrSlowSummaryGivesTheSkippedLineAndNeverThrows() {
    Map<String, Object> params = scheduled();
    ScheduledSummaryHook failing = hook( in -> {
      if ( "after".equals( in.get( "phase" ) ) ) {
        throw new IllegalStateException( "boom" );
      }
      return Map.of( "run", "R", "skipped", "Summary skipped: the assistant couldn't answer" );
    } );
    failing.before( report(), params );
    failing.after( params, true );
    assertEquals( "Here is the report.\n\nSummary skipped: the assistant couldn't answer", params.get( ScheduledSummaryHook.EMAIL_MESSAGE ) );

    Map<String, Object> slow = scheduled();
    ScheduledSummaryHook late = new ScheduledSummaryHook( () -> in -> {
      if ( "after".equals( in.get( "phase" ) ) ) {
        try {
          Thread.sleep( 5000 );
        } catch ( InterruptedException e ) {
          Thread.currentThread().interrupt();
        }
      }
      return Map.of( "run", "R", "skipped", "Summary skipped: late" );
    }, 1000, 100 );
    long t0 = System.currentTimeMillis();
    late.before( report(), slow );
    late.after( slow, true );
    assertTrue( System.currentTimeMillis() - t0 < 3000 );
    assertEquals( "Here is the report.\n\nSummary skipped: late", slow.get( ScheduledSummaryHook.EMAIL_MESSAGE ) );

    Map<String, Object> broken = scheduled();
    ScheduledSummaryHook lookupFails = new ScheduledSummaryHook( () -> {
      throw new LinkageError( "missing class" );
    }, 1000, 1000 );
    lookupFails.before( report(), broken );
    lookupFails.after( broken, true );
    assertEquals( "Here is the report.", broken.get( ScheduledSummaryHook.EMAIL_MESSAGE ) );
  }

  @Test
  public void theLineGoesInOnceAndAnEmptyEmailStartsWithIt() {
    Map<String, Object> params = new HashMap<>();
    params.put( "lineage-id", "L1" );
    ScheduledSummaryHook.addToEmail( params, "line" );
    ScheduledSummaryHook.addToEmail( params, "line" );
    assertEquals( "line", params.get( ScheduledSummaryHook.EMAIL_MESSAGE ) );
  }

  @Test
  public void onlyStudioReportingsOwnBeanIsUsed() {
    IPluginManager plugins = mock( IPluginManager.class );
    PentahoSystem.registerObject( plugins, IPluginManager.class );
    Function<Map<String, Object>, Map<String, Object>> f = in -> null;

    // the plugin isn't installed
    when( plugins.getRegisteredPlugins() ).thenReturn( List.of( "other" ) );
    assertNull( ScheduledSummaryHook.studioBean() );

    // installed, but the bean is in a parent context (where a solution file could put it), not its own
    when( plugins.getRegisteredPlugins() ).thenReturn( List.of( ScheduledSummaryHook.PLUGIN ) );
    DefaultListableBeanFactory parent = new DefaultListableBeanFactory();
    parent.registerSingleton( ScheduledSummaryHook.BEAN, f );
    DefaultListableBeanFactory own = new DefaultListableBeanFactory( parent );
    when( plugins.getBeanFactory( ScheduledSummaryHook.PLUGIN ) ).thenReturn( own );
    when( plugins.getClassLoader( ScheduledSummaryHook.PLUGIN ) ).thenReturn( f.getClass().getClassLoader() );
    assertNull( ScheduledSummaryHook.studioBean() );

    // its own, but from another class loader
    DefaultListableBeanFactory mine = new DefaultListableBeanFactory();
    mine.registerSingleton( ScheduledSummaryHook.BEAN, f );
    when( plugins.getBeanFactory( ScheduledSummaryHook.PLUGIN ) ).thenReturn( mine );
    when( plugins.getClassLoader( ScheduledSummaryHook.PLUGIN ) ).thenReturn( new ClassLoader() { } );
    assertNull( ScheduledSummaryHook.studioBean() );

    // its own, from its class loader
    when( plugins.getClassLoader( ScheduledSummaryHook.PLUGIN ) ).thenReturn( f.getClass().getClassLoader() );
    assertSame( f, ScheduledSummaryHook.studioBean() );

    // not a function
    DefaultListableBeanFactory wrong = new DefaultListableBeanFactory();
    wrong.registerSingleton( ScheduledSummaryHook.BEAN, "text" );
    when( plugins.getBeanFactory( ScheduledSummaryHook.PLUGIN ) ).thenReturn( wrong );
    assertNull( ScheduledSummaryHook.studioBean() );
  }
}
