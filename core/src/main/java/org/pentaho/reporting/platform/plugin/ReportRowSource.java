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

import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.pentaho.platform.api.scheduler2.IReportRowSource;
import org.pentaho.platform.api.scheduler2.RowSource;
import org.pentaho.reporting.engine.classic.core.AttributeNames;
import org.pentaho.reporting.engine.classic.core.DataFactory;
import org.pentaho.reporting.engine.classic.core.MasterReport;
import org.pentaho.reporting.engine.classic.core.ReportDataFactoryException;
import org.pentaho.reporting.engine.classic.core.ReportProcessingException;
import org.pentaho.reporting.engine.classic.core.util.CloseableTableModel;
import org.pentaho.reporting.engine.classic.core.parameters.DefaultParameterContext;
import org.pentaho.reporting.engine.classic.core.parameters.ValidationMessage;
import org.pentaho.reporting.engine.classic.core.parameters.ValidationResult;
import org.pentaho.reporting.engine.classic.core.states.StateUtilities;
import org.pentaho.reporting.engine.classic.core.util.ReportParameterValues;
import org.pentaho.reporting.libraries.resourceloader.ResourceException;

import javax.swing.table.TableModel;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NoSuchElementException;

/**
 * The rows of a report's main query, for a schedule that writes them to a connector table (CWBA-729). The report is
 * read from the repository as the thread's session (the schedule's owner), its parameters are applied and validated as
 * for a run of the report (defaults included), and its main query is run once, with the report's own query limit and
 * timeout. The data cache isn't used: every run reads the source again.
 *
 * <p>At most {@code limit} rows are given: a query with more fails before a single row is handed over, so nothing is
 * written, whatever the connector.</p>
 */
public class ReportRowSource implements IReportRowSource {
  private static final Log logger = LogFactory.getLog( ReportRowSource.class );
  /** The engine's copies of a query's columns, named by position. */
  static final String INDEX_COLUMN = "::column::";

  @Override
  public boolean supports( String path ) {
    return path != null && path.toLowerCase( Locale.ROOT ).endsWith( ".prpt" );
  }

  @Override
  public RowSource rows( String path, Map<String, Object> parameters, long limit ) throws IOException {
    if ( !supports( path ) ) {
      throw new IOException( "Only a report (.prpt) gives rows, not " + path + "." );
    }
    MasterReport report;
    try {
      report = ReportCreator.createReportByName( path );
    } catch ( ResourceException e ) {
      throw new IOException( "The report " + path + " can't be read: " + e.getMessage(), e );
    }
    return rows( report, parameters, limit );
  }

  /** The rows of {@code report}'s main query. */
  RowSource rows( MasterReport report, Map<String, Object> parameters, long limit ) throws IOException {
    if ( limit < 1 ) {
      throw new IllegalArgumentException( "The row limit must be at least 1." );
    }
    String query = report.getQuery();
    if ( query == null || query.isBlank() ) {
      throw new IOException( "The report has no main query, so it has no rows to write." );
    }
    // every run reads the source again: a cached result could be another run's
    report.setAttribute( AttributeNames.Core.NAMESPACE, AttributeNames.Core.DATA_CACHE, Boolean.FALSE );
    ReportParameterValues values = parameterValues( report, parameters == null ? Collections.emptyMap() : parameters );

    // one row more than allowed is enough to know there are too many
    long wanted = limit + 1;
    int reportLimit = report.getQueryLimit();
    if ( reportLimit > 0 && reportLimit < wanted ) {
      wanted = reportLimit;
    }
    values.put( DataFactory.QUERY_LIMIT, (int) Math.min( wanted, Integer.MAX_VALUE ) );
    if ( report.getQueryTimeout() > 0 ) {
      values.put( DataFactory.QUERY_TIMEOUT, report.getQueryTimeout() );
    }

    DefaultParameterContext context;
    try {
      context = new DefaultParameterContext( report, values );
    } catch ( ReportProcessingException e ) {
      throw new IOException( "The report's data sources can't be opened: " + e.getMessage(), e );
    }
    TableModel table;
    try {
      table = context.getDataFactory().queryData( query, context.getParameterValues() );
    } catch ( ReportDataFactoryException | RuntimeException e ) {
      close( context, null );
      throw new IOException( "The report's query failed: " + e.getMessage(), e );
    }
    if ( table == null ) {
      close( context, null );
      throw new IOException( "The report's query \"" + query + "\" gave no result." );
    }
    if ( table.getRowCount() > limit ) {
      close( context, table );
      throw new RowSource.RowLimitExceeded( limit );
    }
    return new Rows( context, table, limit );
  }

  /**
   * The parameter values a run of the report would use: the schedule's, converted as for a run, then validated with
   * the report's defaults filled in.
   *
   * @throws IllegalArgumentException when they aren't valid, saying which and why
   */
  static ReportParameterValues parameterValues( MasterReport report, Map<String, Object> parameters ) throws IOException {
    try {
      DefaultParameterContext context = new DefaultParameterContext( report );
      ValidationResult applied;
      try {
        applied = new ReportContentUtil().applyInputsToReportParameters( report, context, parameters, null );
      } finally {
        context.close();
      }
      if ( !applied.isEmpty() ) {
        throw new IllegalArgumentException( describe( applied ) );
      }
      ValidationResult validated = StateUtilities.validate( report, new ValidationResult() );
      if ( !validated.isEmpty() ) {
        throw new IllegalArgumentException( describe( validated ) );
      }
      return StateUtilities.computeParameterValueSet( report, validated.getParameterValues() );
    } catch ( ReportProcessingException | ResourceException e ) {
      throw new IOException( "The report's parameters can't be read: " + e.getMessage(), e );
    }
  }

  /** "region: a value is required; year: …" */
  static String describe( ValidationResult result ) {
    List<String> parts = new ArrayList<>();
    for ( ValidationMessage m : result.getErrors() ) {
      parts.add( m.getMessage() );
    }
    for ( String name : result.getProperties() ) {
      for ( ValidationMessage m : result.getErrors( name ) ) {
        parts.add( name + ": " + m.getMessage() );
      }
    }
    return parts.isEmpty() ? "they aren't valid." : String.join( "; ", parts ) + ".";
  }

  private static void close( DefaultParameterContext context, TableModel table ) {
    if ( table instanceof CloseableTableModel closeable ) {
      try {
        closeable.close();
      } catch ( RuntimeException e ) {
        logger.debug( "Couldn't close a query result", e );
      }
    }
    try {
      context.close();
    } catch ( ReportDataFactoryException | RuntimeException e ) {
      logger.debug( "Couldn't close the report's data sources", e );
    }
  }

  /** A query's result, row by row; closing it closes the result and the report's data sources. */
  private static final class Rows implements RowSource {
    private final DefaultParameterContext context;
    private final TableModel table;
    private final long limit;
    private final List<Column> columns;
    /** The table's index of each column: the engine adds copies named by position ("::column::0"), left out. */
    private final int[] index;
    private int next;
    private boolean closed;

    Rows( DefaultParameterContext context, TableModel table, long limit ) {
      this.context = context;
      this.table = table;
      this.limit = limit;
      List<Column> cols = new ArrayList<>();
      List<Integer> kept = new ArrayList<>();
      for ( int c = 0; c < table.getColumnCount(); c++ ) {
        String name = table.getColumnName( c );
        if ( name != null && name.startsWith( INDEX_COLUMN ) ) {
          continue;
        }
        kept.add( c );
        cols.add( new Column( name == null || name.isBlank() ? "column" + ( c + 1 ) : name, table.getColumnClass( c ) ) );
      }
      this.columns = Collections.unmodifiableList( cols );
      this.index = kept.stream().mapToInt( Integer::intValue ).toArray();
    }

    @Override
    public List<Column> columns() {
      return columns;
    }

    @Override
    public boolean hasNext() {
      return !closed && next < table.getRowCount();
    }

    @Override
    public Object[] next() {
      if ( !hasNext() ) {
        throw new NoSuchElementException();
      }
      if ( next >= limit ) {
        throw new RowLimitExceeded( limit );
      }
      Object[] row = new Object[ columns.size() ];
      for ( int c = 0; c < row.length; c++ ) {
        row[ c ] = table.getValueAt( next, index[ c ] );
      }
      next++;
      return row;
    }

    @Override
    public void close() {
      if ( !closed ) {
        closed = true;
        ReportRowSource.close( context, table );
      }
    }
  }
}
