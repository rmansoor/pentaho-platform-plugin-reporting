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
import org.junit.AfterClass;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import org.pentaho.platform.api.scheduler2.IReportRowSource;
import org.pentaho.platform.api.scheduler2.RowSource;
import org.pentaho.platform.engine.core.system.PentahoSystem;
import org.pentaho.reporting.engine.classic.core.ClassicEngineBoot;
import org.pentaho.reporting.engine.classic.core.MasterReport;
import org.pentaho.reporting.engine.classic.core.modules.misc.datafactory.sql.DriverConnectionProvider;
import org.pentaho.reporting.engine.classic.core.modules.misc.datafactory.sql.SQLReportDataFactory;
import org.pentaho.reporting.engine.classic.core.parameters.DefaultParameterDefinition;
import org.pentaho.reporting.engine.classic.core.parameters.PlainParameter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/** CWBA-729: a report's main query, run with a schedule's parameters, gives the rows written to a connector table. */
public class ReportRowSourceTest {

  /** Helix's classic-core (JdbcPolicies.TRUST_EMBEDDED) opens embedded in-memory databases only when trusted. */
  private static final String TRUST_EMBEDDED =
    "org.pentaho.reporting.engine.classic.core.modules.misc.datafactory.sql.JdbcPolicy.TrustEmbeddedDatabases";
  private static String trustBefore;

  @BeforeClass
  public static void boot() {
    ClassicEngineBoot.getInstance().start();
    trustBefore = ClassicEngineBoot.getInstance().getEditableConfig().getConfigProperty( TRUST_EMBEDDED );
    ClassicEngineBoot.getInstance().getEditableConfig().setConfigProperty( TRUST_EMBEDDED, "true" );
  }

  @AfterClass
  public static void untrust() {
    ClassicEngineBoot.getInstance().getEditableConfig().setConfigProperty( TRUST_EMBEDDED, trustBefore );
  }

  @After
  public void after() {
    PentahoSystem.clearObjectFactory();
  }

  private static final String URL = "jdbc:hsqldb:mem:cwba729";

  /** Sales by region in an in-memory database; the query keeps the rows of the "region" parameter. */
  private static void sql( String statement ) throws Exception {
    try ( java.sql.Connection c = java.sql.DriverManager.getConnection( URL, "sa", "" );
          java.sql.Statement st = c.createStatement() ) {
      st.execute( statement );
    }
  }

  @Before
  public void data() throws Exception {
    sql( "DROP TABLE sales IF EXISTS" );
    sql( "CREATE TABLE sales ( region VARCHAR(10), amount INTEGER )" );
    sql( "INSERT INTO sales VALUES ( 'East', 10 ), ( 'West', 20 ), ( 'East', 30 ), ( 'East', 40 )" );
  }

  private static MasterReport report( boolean mandatory, String defaultRegion ) {
    MasterReport report = new MasterReport();
    DriverConnectionProvider db = new DriverConnectionProvider();
    db.setDriver( "org.hsqldb.jdbcDriver" );
    db.setUrl( URL );
    db.setProperty( "user", "sa" );
    db.setProperty( "password", "" );
    SQLReportDataFactory sales = new SQLReportDataFactory( db );
    sales.setQuery( "sales", "SELECT region, amount FROM sales WHERE region = ${region} ORDER BY amount", null, null );
    report.setDataFactory( sales );
    report.setQuery( "sales" );
    DefaultParameterDefinition params = new DefaultParameterDefinition();
    PlainParameter region = new PlainParameter( "region", String.class );
    region.setMandatory( mandatory );
    region.setDefaultValue( defaultRegion );
    params.addParameterDefinition( region );
    report.setParameterDefinition( params );
    return report;
  }

  private static List<Object[]> all( RowSource rows ) {
    List<Object[]> out = new ArrayList<>();
    while ( rows.hasNext() ) {
      out.add( rows.next() );
    }
    return out;
  }

  @Test
  public void theMainQuerysRowsWithTheSchedulesParameters() throws Exception {
    try ( RowSource rows = new ReportRowSource().rows( report( true, null ), Map.of( "region", "East", "ignored", "x" ), 1000 ) ) {
      assertEquals( List.of( new RowSource.Column( "REGION", String.class ), new RowSource.Column( "AMOUNT", Integer.class ) ),
        rows.columns() );
      List<Object[]> got = all( rows );
      assertEquals( 3, got.size() );
      assertEquals( "East", got.get( 0 )[ 0 ] );
      assertEquals( 40, got.get( 2 )[ 1 ] );
    }
  }

  @Test
  public void aParameterLeftOutTakesTheReportsDefault() throws Exception {
    try ( RowSource rows = new ReportRowSource().rows( report( false, "West" ), Map.of(), 1000 ) ) {
      List<Object[]> got = all( rows );
      assertEquals( 1, got.size() );
      assertEquals( 20, got.get( 0 )[ 1 ] );
    }
  }

  @Test
  public void aMissingMandatoryParameterIsRefusedSayingWhich() throws Exception {
    try {
      new ReportRowSource().rows( report( true, null ), Map.of(), 1000 );
      fail();
    } catch ( IllegalArgumentException e ) {
      assertTrue( e.getMessage(), e.getMessage().startsWith( "region: " ) );
    }
  }

  @Test
  public void moreRowsThanTheLimitFailBeforeAnyRowIsGiven() throws Exception {
    try {
      new ReportRowSource().rows( report( true, null ), Map.of( "region", "East" ), 2 );
      fail();
    } catch ( RowSource.RowLimitExceeded e ) {
      assertEquals( 2, e.limit() );
    }
    // exactly the limit is fine
    try ( RowSource rows = new ReportRowSource().rows( report( true, null ), Map.of( "region", "East" ), 3 ) ) {
      assertEquals( 3, all( rows ).size() );
    }
  }

  @Test
  public void theReportsOwnQueryLimitHolds() throws Exception {
    MasterReport report = report( true, null );
    report.setQueryLimit( 2 );
    try ( RowSource rows = new ReportRowSource().rows( report, Map.of( "region", "East" ), 1000 ) ) {
      assertEquals( 2, all( rows ).size() );
    }
  }

  @Test
  public void everyRunQueriesTheSourceAgain() throws Exception {
    MasterReport report = report( true, null );
    try ( RowSource rows = new ReportRowSource().rows( report, Map.of( "region", "East" ), 1000 ) ) {
      assertEquals( 3, all( rows ).size() );
    }
    sql( "INSERT INTO sales VALUES ( 'East', 50 )" );
    try ( RowSource rows = new ReportRowSource().rows( report, Map.of( "region", "East" ), 1000 ) ) {
      assertEquals( "not a cached result", 4, all( rows ).size() );
    }
  }

  @Test
  public void onlyReports() {
    ReportRowSource source = new ReportRowSource();
    assertTrue( source.supports( "/public/Sales.PRPT" ) );
    assertFalse( source.supports( "/public/Load.ktr" ) );
    assertFalse( source.supports( null ) );
  }

  @Test
  public void thePluginPublishesIt() {
    LifecycleListener.registerRowSource();
    assertTrue( PentahoSystem.get( IReportRowSource.class ) instanceof ReportRowSource );
  }
}
