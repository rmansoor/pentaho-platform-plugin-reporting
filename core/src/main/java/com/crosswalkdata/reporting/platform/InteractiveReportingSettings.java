/* SPDX-FileCopyrightText: 2026 CrossWalk Data
 * SPDX-License-Identifier: LicenseRef-CrossWalk-Proprietary */

package com.crosswalkdata.reporting.platform;

import java.io.File;
import java.util.function.Function;

import org.pentaho.platform.api.engine.IApplicationContext;
import org.pentaho.platform.engine.core.system.PentahoSystem;

/**
 * Interactive Reporting's settings, which the report outputs read for their limits (CWBA-1132). Interactive Reporting is
 * optional and isn't in the Helix server. Without it, its settings file isn't there, and asking for a setting made the
 * platform log an ERROR on every report run. A missing file now gives the default without asking.
 */
public final class InteractiveReportingSettings {
  /** The file, under the solution folder's system folder. */
  public static final String FILE = "pentaho-interactive-reporting/settings.xml";

  private InteractiveReportingSettings() {
  }

  /** The setting, or {@code def} when Interactive Reporting isn't installed or doesn't set it. */
  public static String get( String name, String def ) {
    return get( name, def, PentahoSystem.getApplicationContext() );
  }

  static String get( String name, String def, IApplicationContext context ) {
    return get( name, def, installed( context ), n -> PentahoSystem.getSystemSetting( FILE, n, def ) );
  }

  static String get( String name, String def, boolean installed, Function<String, String> setting ) {
    return installed ? setting.apply( name ) : def;
  }

  /**
   * Whether the settings file is there. When the server's folders can't be told (no application context), it is asked
   * for as before.
   */
  static boolean installed( IApplicationContext context ) {
    if ( context == null ) {
      return true;
    }
    String path = context.getSolutionPath( "system/" + FILE );
    return path == null || new File( path ).isFile();
  }
}
