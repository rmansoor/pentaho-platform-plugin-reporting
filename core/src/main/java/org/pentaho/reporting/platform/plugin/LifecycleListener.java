/*! ******************************************************************************
 *
 * Pentaho
 *
 * Copyright (C) 2024 - 2026 by Pentaho Canada Inc. : http://www.pentaho.com
 *
 * Use of this software is governed by the Business Source License included
 * in the LICENSE.TXT file.
 *
 * Change Date: 2030-06-15
 ******************************************************************************/



package org.pentaho.reporting.platform.plugin;

import org.pentaho.platform.api.engine.IPluginLifecycleListener;
import org.pentaho.platform.api.engine.PluginLifecycleException;
import org.pentaho.platform.api.scheduler2.IReportRowSource;
import org.pentaho.platform.engine.core.system.PentahoSystem;
import org.pentaho.platform.engine.core.system.objfac.references.SingletonPentahoObjectReference;
import org.pentaho.reporting.libraries.base.util.ObjectUtilities;

import java.util.HashMap;

public class LifecycleListener implements IPluginLifecycleListener {

  public void init() throws PluginLifecycleException {
    useThisPluginsClassLoader();
    // load reporting plugin
    final ReportingSystemStartupListener startupListener = new ReportingSystemStartupListener();
    startupListener.startup( null );
    registerRowSource();
  }

  /**
   * CWBA-729: the rows of a report's main query, for schedules that write them to a connector table. Published by
   * name, as {@link IReportRowSource}; a server that can't take it still runs reports as before.
   */
  static void registerRowSource() {
    try {
      PentahoSystem.registerReference( new SingletonPentahoObjectReference<>( IReportRowSource.class, new ReportRowSource(),
        new HashMap<>(), 0 ), IReportRowSource.class );
    } catch ( RuntimeException | LinkageError e ) {
      org.apache.commons.logging.LogFactory.getLog( LifecycleListener.class )
        .warn( "Report rows for connector tables are off: " + e.getMessage() );
    }
  }

  public void loaded() throws PluginLifecycleException {
  }

  public void unLoaded() throws PluginLifecycleException {
    stopUsingThisPluginsClassLoader();
  }

  /**
   * CWBA-877: the Reporting engine is in this plugin, not in the web application. The shared libraries that stay in the
   * web application ({@code libbase}, {@code libloader}) find the engine's classes and configuration through
   * {@link ObjectUtilities}, which otherwise uses the calling thread's context class loader: from the importer, the
   * scheduler or a report row source that is the web application's, which doesn't see the engine. So they get this
   * plugin's class loader. Its parent is the web application's, so every other user of those libraries (data-access,
   * the formula step, chart beans) still finds what it found before. While the engine is still in the web
   * application this changes nothing that can be seen.
   */
  static void useThisPluginsClassLoader() {
    ObjectUtilities.setClassLoader( LifecycleListener.class.getClassLoader() );
  }

  /** Undoes {@link #useThisPluginsClassLoader()} when the plugin unloads, unless another loader was set since. */
  static void stopUsingThisPluginsClassLoader() {
    synchronized ( ObjectUtilities.class ) {
      if ( ObjectUtilities.getClassLoader() == LifecycleListener.class.getClassLoader() ) {
        ObjectUtilities.setClassLoader( null );
      }
    }
  }

}
