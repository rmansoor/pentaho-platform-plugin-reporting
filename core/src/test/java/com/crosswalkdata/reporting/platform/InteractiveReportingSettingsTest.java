/* SPDX-FileCopyrightText: 2026 CrossWalk Data
 * SPDX-License-Identifier: LicenseRef-CrossWalk-Proprietary */

package com.crosswalkdata.reporting.platform;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.Test;
import org.pentaho.platform.api.engine.IApplicationContext;

public class InteractiveReportingSettingsTest {

  private static IApplicationContext solution( Path root ) {
    IApplicationContext context = mock( IApplicationContext.class );
    when( context.getSolutionPath( "system/" + InteractiveReportingSettings.FILE ) )
      .thenReturn( root.resolve( "system" ).resolve( InteractiveReportingSettings.FILE ).toString() );
    return context;
  }

  @Test
  public void withoutInteractiveReportingTheSettingIsntAskedFor() throws Exception {
    Path root = Files.createTempDirectory( "solution" );
    assertFalse( InteractiveReportingSettings.installed( solution( root ) ) );
    AtomicInteger asked = new AtomicInteger();
    assertEquals( "-1", InteractiveReportingSettings.get( "export-query-limit", "-1", false, n -> {
      asked.incrementAndGet();
      return "5";
    } ) );
    assertEquals( "the platform logs an ERROR for a missing settings file: it isn't asked", 0, asked.get() );
  }

  @Test
  public void withInteractiveReportingItsSettingCounts() throws Exception {
    Path root = Files.createTempDirectory( "solution" );
    File settings = root.resolve( "system" ).resolve( InteractiveReportingSettings.FILE ).toFile();
    assertTrue( settings.getParentFile().mkdirs() );
    Files.writeString( settings.toPath(), "<settings><export-query-limit>5</export-query-limit></settings>" );
    assertTrue( InteractiveReportingSettings.installed( solution( root ) ) );
    assertEquals( "5", InteractiveReportingSettings.get( "export-query-limit", "-1", true, n -> "5" ) );
  }

  @Test
  public void withoutAnApplicationContextItIsAskedForAsBefore() {
    assertTrue( InteractiveReportingSettings.installed( null ) );
  }
}
