/*! ******************************************************************************
 *
 * Pentaho
 *
 * Copyright (C) 2026 by Pentaho Canada Inc. : http://www.pentaho.com
 *
 * Use of this software is governed by the Business Source License included
 * in the LICENSE.TXT file.
 *
 * Change Date: 2030-06-15
 ******************************************************************************/

package org.pentaho.reporting.platform.plugin;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * CWBA-835: since CWBA-773 the dashboard framework (pentaho-cdf) is the optional Legacy dashboards package, so the
 * report viewer page links nothing of it: such a link would answer 404 on every report view without the package.
 * Impromptu's style still comes with impromptu itself, through RequireJS (system/helix-prompt-libs, CWBA-834).
 */
public class ReportViewerPageTest {

  @Test
  public void theViewerPageLinksNothingFromTheDashboardFramework() throws Exception {
    Path page = Paths.get( "src/main/javascript/reportviewer/report.html" );
    assertTrue( "run from the core module: " + page.toAbsolutePath(), Files.exists( page ) );
    String html = new String( Files.readAllBytes( page ), StandardCharsets.UTF_8 );
    assertFalse( html.contains( "content/pentaho-cdf/" ) );
    assertFalse( html.contains( "plugin/pentaho-cdf/" ) );
  }
}
