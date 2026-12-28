/* SPDX-FileCopyrightText: 2026 CrossWalk Data
 * SPDX-License-Identifier: LicenseRef-CrossWalk-Proprietary */

package org.pentaho.reporting.platform.plugin;

import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.pentaho.platform.api.engine.IPluginManager;
import org.pentaho.platform.engine.core.system.PentahoSystem;
import org.pentaho.reporting.engine.classic.core.MasterReport;
import org.springframework.beans.factory.HierarchicalBeanFactory;
import org.springframework.beans.factory.ListableBeanFactory;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * CWBA-1017: lets Studio Reporting add a short summary of a scheduled run's printed totals to the email (CWBA-1011's
 * rules: an administrator opts each schedule in). This plugin only calls it: before rendering, so it can collect the
 * report-footer figures during the one render, and after, for the text. The report is never changed by what is written,
 * and it is always delivered: any error or time-out here only costs the summary.
 *
 * <p>The callee is one bean, {@link #BEAN}, taken only from Studio Reporting's own plugin (its bean factory, not a
 * parent, and a class from that plugin's class loader), so no other solution file can stand in for it. Its type is a
 * plain {@code Function<Map, Map>}, so the two plugins share no class:</p>
 * <ul>
 *   <li>{@code {phase: "before", report, params}} answers null (the schedule isn't opted in) or {@code {run, skipped}},
 *   where {@code skipped} is the "Summary skipped" line to use if the second call fails;</li>
 *   <li>{@code {phase: "after", run, params, ok}} answers {@code {email}} (a line for the email, or none).</li>
 * </ul>
 */
public class ScheduledSummaryHook {
  private static final Log LOG = LogFactory.getLog( ScheduledSummaryHook.class );
  public static final String PLUGIN = "studio-reporting";
  public static final String BEAN = "studio-reporting.scheduledSummary";
  public static final String EMAIL_MESSAGE = "_SCH_EMAIL_MESSAGE";
  static final long BEFORE_SECONDS = 5;
  static final long AFTER_SECONDS = 30;

  private final Supplier<Function<Map<String, Object>, Map<String, Object>>> lookup;
  private final long beforeMs;
  private final long afterMs;
  private Function<Map<String, Object>, Map<String, Object>> hook;
  private Object run;
  private String skipped;

  public ScheduledSummaryHook() {
    this( ScheduledSummaryHook::studioBean, BEFORE_SECONDS * 1000, AFTER_SECONDS * 1000 );
  }

  ScheduledSummaryHook( Supplier<Function<Map<String, Object>, Map<String, Object>>> lookup, long beforeMs, long afterMs ) {
    this.lookup = lookup;
    this.beforeMs = beforeMs;
    this.afterMs = afterMs;
  }

  /** Studio Reporting's bean, or null when that plugin isn't there or didn't register it itself. */
  @SuppressWarnings( "unchecked" )
  static Function<Map<String, Object>, Map<String, Object>> studioBean() {
    IPluginManager plugins = PentahoSystem.get( IPluginManager.class );
    if ( plugins == null || !plugins.getRegisteredPlugins().contains( PLUGIN ) ) {
      return null;
    }
    ListableBeanFactory factory = plugins.getBeanFactory( PLUGIN );
    if ( factory == null ) {
      return null;
    }
    // its own definitions only: a parent context (the system's) could be given beans by any solution file
    boolean own = factory instanceof HierarchicalBeanFactory h ? h.containsLocalBean( BEAN ) : factory.containsBeanDefinition( BEAN );
    if ( !own ) {
      return null;
    }
    Object bean = factory.getBean( BEAN );
    ClassLoader loader = plugins.getClassLoader( PLUGIN );
    if ( !( bean instanceof Function ) || loader == null || bean.getClass().getClassLoader() != loader ) {
      LOG.warn( "Scheduled summary: " + BEAN + " isn't Studio Reporting's own; not used" );
      return null;
    }
    return (Function<Map<String, Object>, Map<String, Object>>) bean;
  }

  /** Whether these are a scheduled run's values (a run by hand has no lineage id). */
  static boolean scheduled( Map<String, Object> params ) {
    Object id = params == null ? null : params.get( SimpleReportingAction.RESERVEDMAPKEY_LINEAGE_ID );
    return id != null && !String.valueOf( id ).isBlank();
  }

  /** Before rendering. Never throws. */
  public void before( MasterReport report, Map<String, Object> params ) {
    if ( !scheduled( params ) ) {
      return;
    }
    try {
      hook = lookup.get();
      if ( hook == null ) {
        return;
      }
      Map<String, Object> in = new HashMap<>();
      in.put( "phase", "before" );
      in.put( "report", report );
      in.put( "params", params );
      Map<String, Object> out = call( in, beforeMs );
      if ( out != null ) {
        run = out.get( "run" );
        skipped = out.get( "skipped" ) == null ? null : String.valueOf( out.get( "skipped" ) );
      }
    } catch ( Throwable t ) {
      // not known whether the schedule was opted in, so no line in the email; the reason is in the log
      LOG.warn( "Scheduled summary: skipped before the run: " + t );
      hook = null;
    }
  }

  /** After rendering (also when it failed). Never throws; puts the summary or the skipped line in the email. */
  public void after( Map<String, Object> params, boolean ok ) {
    if ( hook == null || run == null ) {
      return;
    }
    String line;
    try {
      Map<String, Object> in = new HashMap<>();
      in.put( "phase", "after" );
      in.put( "run", run );
      in.put( "params", params );
      in.put( "ok", ok );
      Map<String, Object> out = call( in, afterMs );
      line = out == null || out.get( "email" ) == null ? null : String.valueOf( out.get( "email" ) );
    } catch ( Throwable t ) {
      LOG.warn( "Scheduled summary: skipped after the run: " + t );
      line = skipped;
    }
    if ( line != null && !line.isBlank() ) {
      addToEmail( params, line );
    }
  }

  /** Puts a line below the email's text, once (as Studio's TableBackgroundAction.addToEmail does). */
  static void addToEmail( Map<String, Object> params, String line ) {
    try {
      Object msg = params.get( EMAIL_MESSAGE );
      if ( msg != null && String.valueOf( msg ).contains( line ) ) {
        return;
      }
      params.put( EMAIL_MESSAGE, ( msg == null || String.valueOf( msg ).isBlank() ? "" : msg + "\n\n" ) + line );
    } catch ( RuntimeException e ) {
      LOG.warn( "Scheduled summary: the email text couldn't be changed: " + e );
    }
  }

  /** Runs the call on its own thread with the run's session, security context and class loader, and a time limit. */
  private Map<String, Object> call( Map<String, Object> in, long limitMs ) throws Exception {
    Function<Map<String, Object>, Map<String, Object>> h = hook;
    FutureTask<Map<String, Object>> task = new FutureTask<>( () -> h.apply( in ) );
    org.pentaho.platform.api.engine.IPentahoSession session = org.pentaho.platform.engine.core.system.PentahoSessionHolder.getSession();
    org.springframework.security.core.context.SecurityContext security = org.springframework.security.core.context.SecurityContextHolder.getContext();
    Thread worker = new Thread( () -> {
      org.pentaho.platform.engine.core.system.PentahoSessionHolder.setSession( session );
      org.springframework.security.core.context.SecurityContextHolder.setContext( security );
      try {
        task.run();
      } finally {
        org.springframework.security.core.context.SecurityContextHolder.clearContext();
        org.pentaho.platform.engine.core.system.PentahoSessionHolder.removeSession();
      }
    }, "reporting-scheduled-summary" );
    worker.setDaemon( true );
    worker.setContextClassLoader( Thread.currentThread().getContextClassLoader() );
    worker.start();
    try {
      return task.get( limitMs, TimeUnit.MILLISECONDS );
    } catch ( java.util.concurrent.ExecutionException e ) {
      throw e.getCause() instanceof Exception ex ? ex : new Exception( e.getCause() );
    } finally {
      task.cancel( true );
    }
  }
}
