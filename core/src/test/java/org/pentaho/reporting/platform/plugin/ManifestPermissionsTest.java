/* SPDX-FileCopyrightText: 2026 CrossWalk Data
 * SPDX-License-Identifier: LicenseRef-CrossWalk-Proprietary */

package org.pentaho.reporting.platform.plugin;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.File;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.Test;

/**
 * CWBA-1116: the reporting runtime declares the Reporting permissions and guards its file type and API with them. It
 * ships inside the server, so the server gives them to the roles that could already use content (no one loses
 * reports); studio-reporting requires this plugin and uses the same permissions.
 */
public class ManifestPermissionsTest {

  static JsonNode manifest() throws Exception {
    return new ObjectMapper().readTree(
      new File( "../assemblies/web/src/main/resources/package-res/helix-plugin.json" ) );
  }

  @Test
  public void declaresUseAndDesignInEveryLanguage() throws Exception {
    JsonNode m = manifest();
    assertEquals( "reporting", m.path( "id" ).asText() );
    Set<String> ids = new HashSet<>();
    for ( JsonNode p : m.path( "permissions" ) ) {
      ids.add( p.path( "id" ).asText() );
      for ( String lang : List.of( "de", "es", "fr", "zh-CN" ) ) {
        assertTrue( p + " " + lang, p.path( "labels" ).path( lang ).asText().length() > 0 );
        assertTrue( p + " " + lang, p.path( "descriptions" ).path( lang ).asText().length() > 0 );
      }
    }
    assertEquals( Set.of( "reporting.use", "reporting.design" ), ids );
  }

  @Test
  public void bothKeepTheAccessPeopleHadToReports() throws Exception {
    // reports were usable before these permissions existed: on an upgrade, the roles that could use content get them
    for ( JsonNode p : manifest().path( "permissions" ) ) {
      assertTrue( p.path( "id" ).asText(), p.path( "keepAccess" ).asBoolean( false ) );
    }
  }

  @Test
  public void reportsNeedUseAndEditingNeedsDesign() throws Exception {
    JsonNode prpt = manifest().path( "provides" ).path( "contentTypes" ).get( 0 );
    assertEquals( "prpt", prpt.path( "id" ).asText() );
    assertEquals( "reporting.use", prpt.path( "guards" ).path( "view" ).asText() );
    assertEquals( "reporting.use", prpt.path( "guards" ).path( "run" ).asText() );
    assertEquals( "reporting.design", prpt.path( "guards" ).path( "edit" ).asText() );
  }

  @Test
  public void theApiNeedsUse() throws Exception {
    JsonNode api = manifest().path( "provides" ).path( "restPaths" ).get( 0 );
    // JobManager and CacheManagerEndpoint are served under /plugin/reporting/api
    assertEquals( "/plugin/reporting/api", api.path( "path" ).asText() );
    assertEquals( "reporting.use", api.path( "guards" ).path( "view" ).asText() );
  }

  @Test
  public void everyGuardNamesItsOwnPermission() throws Exception {
    JsonNode m = manifest();
    Set<String> declared = new HashSet<>();
    m.path( "permissions" ).forEach( p -> declared.add( p.path( "id" ).asText() ) );
    m.path( "provides" ).forEach( kind -> kind.forEach( item ->
      item.path( "guards" ).forEach( g -> assertTrue( g.asText(), declared.contains( g.asText() ) ) ) ) );
  }
}
