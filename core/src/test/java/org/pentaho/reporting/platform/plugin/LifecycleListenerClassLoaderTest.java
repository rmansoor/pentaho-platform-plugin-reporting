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

import org.junit.After;
import org.junit.Test;
import org.pentaho.reporting.libraries.base.util.ObjectUtilities;

import java.net.URL;
import java.net.URLClassLoader;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

/**
 * CWBA-877: the plugin's lifecycle points the shared libraries' class loading at this plugin, and undoes it on unload.
 * With that loader set, classes that are not the engine's (a formula class, a libbase class) still resolve, because
 * the plugin's loader has the web application's as its parent.
 */
public class LifecycleListenerClassLoaderTest {

  @After
  public void reset() {
    ObjectUtilities.setClassLoader( null );
  }

  @Test
  public void initPointsTheSharedLibrariesAtThePluginsLoaderAndUnloadUndoesIt() throws Exception {
    LifecycleListener.useThisPluginsClassLoader();
    assertSame( LifecycleListener.class.getClassLoader(), ObjectUtilities.getClassLoader() );
    assertSame( LifecycleListener.class.getClassLoader(), ObjectUtilities.getClassLoader( String.class ) );
    LifecycleListener.stopUsingThisPluginsClassLoader();
    assertNull( ObjectUtilities.getClassLoader() );
  }

  @Test
  public void unloadLeavesAnotherLoaderThatWasSetSinceAlone() {
    LifecycleListener.useThisPluginsClassLoader();
    ClassLoader other = new URLClassLoader( new URL[ 0 ], getClass().getClassLoader() );
    ObjectUtilities.setClassLoader( other );
    LifecycleListener.stopUsingThisPluginsClassLoader();
    assertSame( other, ObjectUtilities.getClassLoader() );
  }

  @Test
  public void nonEngineClassesAndResourcesStillResolveWithAPluginLoaderSet() throws Exception {
    // a plugin's loader: empty itself, with the web application's loader (here the test's) as its parent
    ClassLoader plugin = new URLClassLoader( new URL[ 0 ], getClass().getClassLoader() );
    ObjectUtilities.setClassLoader( plugin );
    // a formula class (libformula, used by the PDI formula step and Pentaho Metadata) and a libbase class
    assertNotNull( ObjectUtilities.loadAndInstantiate( "org.pentaho.reporting.libraries.formula.DefaultFormulaContext",
      ObjectUtilities.class, Object.class ) );
    assertNotNull( ObjectUtilities.loadAndInstantiate( "org.pentaho.reporting.libraries.base.config.HierarchicalConfiguration",
      ObjectUtilities.class, Object.class ) );
    // and a resource of a shared library, the way the libraries read their configuration
    assertNotNull( ObjectUtilities.getResourceRelative( "/org/pentaho/reporting/libraries/formula/libformula.properties",
      ObjectUtilities.class ) );
  }
}
