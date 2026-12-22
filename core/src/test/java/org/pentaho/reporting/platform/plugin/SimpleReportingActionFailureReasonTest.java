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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

/** CWBA-747: the engine's refusal to run a PDI transformation becomes the run's failure reason. */
public class SimpleReportingActionFailureReasonTest {

  /** Stands in for the engine's refusal: matched by simple name. */
  static class KettleRunRefusedException extends Exception {
    KettleRunRefusedException( String message ) {
      super( message );
    }
  }

  /** Like the engine's StackableException: chains through getParentThrowable(), not getCause(). */
  public static class Stackable extends Exception {
    private final Throwable parent;

    Stackable( String message, Throwable parent ) {
      super( message );
      this.parent = parent;
    }

    public Throwable getParentThrowable() {
      return parent;
    }
  }

  private static final String WHY = "The transformation 'Sales' of this data source may not run on this server: …";

  @Test
  public void theRefusalIsFoundThroughEitherChain() {
    Throwable refusal = new KettleRunRefusedException( WHY );
    assertEquals( WHY, SimpleReportingAction.refusal( refusal ) );
    assertEquals( WHY, SimpleReportingAction.refusal( new RuntimeException( "outer", new Stackable( "mid", refusal ) ) ) );
  }

  @Test
  public void otherFailuresGiveNoReason() {
    assertNull( SimpleReportingAction.refusal( new IllegalStateException( "jdbc:h2:mem: broke" ) ) );
    assertNull( SimpleReportingAction.refusal( new Stackable( "no parent", null ) ) );
    assertNull( SimpleReportingAction.refusal( null ) );
  }

  @Test
  public void aNewActionHasNoReason() {
    assertNull( new SimpleReportingAction().getFailureReason() );
  }
}
