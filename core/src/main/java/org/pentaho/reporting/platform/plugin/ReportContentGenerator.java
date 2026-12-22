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

import java.io.File;
import java.io.OutputStream;
import java.io.UnsupportedEncodingException;
import java.net.URLDecoder;
import java.util.Map;

import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.pentaho.platform.api.engine.IParameterProvider;
import org.pentaho.platform.api.repository2.unified.IUnifiedRepository;
import org.pentaho.platform.api.repository2.unified.RepositoryFile;
import org.pentaho.platform.engine.core.system.PentahoSystem;
import org.pentaho.platform.plugin.services.pluginmgr.PluginClassLoader;
import org.pentaho.platform.util.UUIDUtil;
import org.pentaho.reporting.engine.classic.core.modules.output.table.html.HtmlTableModule;

public class ReportContentGenerator extends ParameterContentGenerator {
  /**
   *
   */
  private static final long serialVersionUID = 1L;

  public enum RENDER_TYPE {
    REPORT, XML, PARAMETER, DOWNLOAD
  }

  private static final Log log = LogFactory.getLog( ReportContentGenerator.class );

  public ReportContentGenerator() {
  }

  /**
   * A report that couldn't be made, before any of it was sent (CWBA-688). Thrown instead of writing the message into
   * a successful response, so the caller gets an error status (the platform answers it with 500) and can tell.
   */
  public static class ReportFailedException extends Exception {
    private static final long serialVersionUID = 1L;

    public ReportFailedException( final String message, final Throwable cause ) {
      super( message, cause );
    }
  }

  /** The output stream, counting what has been written: an error once content has started can only be appended. */
  static final class CountingOutputStream extends java.io.FilterOutputStream {
    private long count;

    CountingOutputStream( final OutputStream out ) {
      super( out );
    }

    @Override
    public void write( final int b ) throws java.io.IOException {
      out.write( b );
      count++;
    }

    @Override
    public void write( final byte[] b, final int off, final int len ) throws java.io.IOException {
      out.write( b, off, len );
      count += len;
    }

    long count() {
      return count;
    }
  }

  @Override
  public void createContent( final OutputStream target ) throws Exception {
    final CountingOutputStream outputStream = target == null ? null : new CountingOutputStream( target );
    final String id = UUIDUtil.getUUIDAsString();
    String path = null;
    RENDER_TYPE renderMode = null;
    setInstanceId( id );
    IUnifiedRepository unifiedRepository = PentahoSystem.get( IUnifiedRepository.class, null );
    final IParameterProvider requestParams = getRequestParameters();
    final IParameterProvider pathParams = getPathParameters();
    if ( requestParams != null && requestParams.getStringParameter( "path", null ) != null ) {
      path = requestParams.getStringParameter( "path", "" ); //$NON-NLS-1$ //$NON-NLS-2$
    } else if ( pathParams != null && pathParams.getStringParameter( "path", null ) != null ) {
      path = pathParams.getStringParameter( "path", "" ); //$NON-NLS-1$ //$NON-NLS-2$
    }
    path = URLDecoder.decode( path, "UTF-8" );

    if ( requestParams != null && requestParams.getStringParameter( "renderMode", null ) != null ) {
      renderMode =
          RENDER_TYPE.valueOf( requestParams
              .getStringParameter( "renderMode", RENDER_TYPE.REPORT.toString() ).toUpperCase() ); //$NON-NLS-1$
    } else if ( pathParams != null && pathParams.getStringParameter( "renderMode", null ) != null ) {
      renderMode =
          RENDER_TYPE.valueOf( pathParams
              .getStringParameter( "renderMode", RENDER_TYPE.REPORT.toString() ).toUpperCase() ); //$NON-NLS-1$
    }

    // If render mode is not passed in the request or path parameter, then we will assume that the render type is REPORT
    if ( renderMode == null ) {
      renderMode = RENDER_TYPE.REPORT;
    }

    RepositoryFile prptFile = unifiedRepository.getFile( path );

    try {
      switch ( renderMode ) {
        case DOWNLOAD: {
          final DownloadReportContentHandler contentHandler =
              new DownloadReportContentHandler( userSession, parameterProviders.get( "path" ) ); //$NON-NLS-1$
          contentHandler.createDownloadContent( outputStream, idTopath( prptFile.getPath() ) );
          break;
        }
        case REPORT: {
          // create inputs from request parameters
          final ExecuteReportContentHandler executeReportContentHandler =
             new ExecuteReportContentHandler( this ); //$NON-NLS-1$
          executeReportContentHandler.createReportContent( outputStream, prptFile.getId(), prptFile.getPath(), false );
          break;
        }
        default:
          throw new IllegalArgumentException();
      }
    } catch ( Exception ex ) {
      final String exceptionMessage = ex.getMessage() != null ? ex.getMessage() : ex.getClass().getName();
      log.error( exceptionMessage, ex );

      if ( outputStream == null ) {
        throw new IllegalArgumentException();
      }
      if ( outputStream.count() == 0 ) {
        // nothing sent yet: fail the request, so it doesn't answer 200 with an error text as its content (CWBA-688)
        throw new ReportFailedException( exceptionMessage, ex );
      }
      // part of the report has gone out already: the status can't change any more, so say it at the end
      outputStream.write( exceptionMessage.getBytes( "UTF-8" ) ); //$NON-NLS-1$
      outputStream.flush();
    }
  }

  public String getInstanceId() {
    return instanceId;
  }

  public Map<String, IParameterProvider> getParameterProviders() {
    return parameterProviders;
  }

  public Log getLogger() {
    return log;
  }

  public String getMimeType() {
    final IParameterProvider requestParams = getRequestParameters();
    final IParameterProvider pathParams = getPathParameters();
    RENDER_TYPE renderMode = null;
    String path = null;
    IUnifiedRepository unifiedRepository = PentahoSystem.get( IUnifiedRepository.class, null );
    if ( requestParams != null && requestParams.getStringParameter( "renderMode", null ) != null ) {
      renderMode =
          RENDER_TYPE.valueOf( requestParams
              .getStringParameter( "renderMode", RENDER_TYPE.REPORT.toString() ).toUpperCase() ); //$NON-NLS-1$
    } else if ( pathParams != null && pathParams.getStringParameter( "renderMode", null ) != null ) {
      renderMode =
          RENDER_TYPE.valueOf( pathParams
              .getStringParameter( "renderMode", RENDER_TYPE.REPORT.toString() ).toUpperCase() ); //$NON-NLS-1$
    }
    // If render mode is not passed in the request or path parameter, then we will assume that the render type is REPORT
    if ( renderMode == null ) {
      renderMode = RENDER_TYPE.REPORT;
    }
    if ( renderMode.equals( RENDER_TYPE.XML ) || renderMode.equals( RENDER_TYPE.PARAMETER ) ) {
      return "text/xml"; //$NON-NLS-1$
    } else if ( renderMode.equals( RENDER_TYPE.DOWNLOAD ) ) {
      // perhaps we can invent our own mime-type or use application/zip?
      return "application/octet-stream"; //$NON-NLS-1$
    }
    try {
      if ( requestParams != null && requestParams.getStringParameter( "path", null ) != null ) {
        path = requestParams.getStringParameter( "path", "" ); //$NON-NLS-1$ //$NON-NLS-2$
      } else if ( pathParams != null && pathParams.getStringParameter( "path", null ) != null ) {
        path = pathParams.getStringParameter( "path", "" ); //$NON-NLS-1$ //$NON-NLS-2$
      }
      path = idTopath( URLDecoder.decode( path, "UTF-8" ) );
    } catch ( UnsupportedEncodingException e ) {
      e.printStackTrace();
    }

    RepositoryFile prptFile = unifiedRepository.getFile( path );
    final boolean isMobile = "true".equals( requestParams.getStringParameter( "mobile", "false" ) ); //$NON-NLS-1$ //$NON-NLS-2$

    final SimpleReportingComponent reportComponent = new SimpleReportingComponent();
    final Map<String, Object> inputs = createInputs( requestParams );
    reportComponent.setForceDefaultOutputTarget( isMobile );
    if ( prptFile.getPath().endsWith( ".prpti" ) ) {
      reportComponent.setForceUnlockPreferredOutput( true );
    }
    reportComponent.setDefaultOutputTarget( HtmlTableModule.TABLE_HTML_PAGE_EXPORT_TYPE );
    reportComponent.setReportFileId( prptFile.getId() );
    reportComponent.setInputs( inputs );
    return reportComponent.getMimeType();
  }

  public String getSystemRelativePluginPath( ClassLoader classLoader ) {
    File dir = getPluginDir( classLoader );
    if ( dir == null ) {
      return null;
    }
    // get the full path with \ converted to /
    String path = dir.getAbsolutePath().replace( "\\", RepositoryFile.SEPARATOR );
    int pos = path.lastIndexOf( RepositoryFile.SEPARATOR + "system" + RepositoryFile.SEPARATOR ); //$NON-NLS-1$
    if ( pos != -1 ) {
      path = path.substring( pos + 8 );
    }
    return path;
  }

  protected File getPluginDir( ClassLoader classLoader ) {
    if ( classLoader instanceof PluginClassLoader ) {
      return ( (PluginClassLoader) classLoader ).getPluginDir();
    }
    return null;
  }

}
