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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import java.io.ByteArrayOutputStream;

import org.junit.Test;

/** CWBA-688: the generator can tell whether any of the report reached the caller before it failed. */
public class ReportContentGeneratorFailureTest {

  @Test
  public void countsWhatIsWritten() throws Exception {
    final ByteArrayOutputStream target = new ByteArrayOutputStream();
    final ReportContentGenerator.CountingOutputStream out = new ReportContentGenerator.CountingOutputStream( target );
    assertEquals( 0, out.count() );
    out.write( 'a' );
    out.write( "bcd".getBytes( "UTF-8" ) );
    out.write( "xyz".getBytes( "UTF-8" ), 1, 2 );
    assertEquals( 6, out.count() );
    assertEquals( "abcdyz", target.toString( "UTF-8" ) );
  }

  @Test
  public void failureKeepsMessageAndCause() {
    final IllegalStateException cause = new IllegalStateException( "no dialect" );
    final ReportContentGenerator.ReportFailedException e =
      new ReportContentGenerator.ReportFailedException( "Report validation failed.", cause );
    assertEquals( "Report validation failed.", e.getMessage() );
    assertSame( cause, e.getCause() );
  }
}
