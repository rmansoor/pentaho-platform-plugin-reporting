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

import java.util.HashMap;

public class LifecycleListener implements IPluginLifecycleListener {

  public void init() throws PluginLifecycleException {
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
  }

}
