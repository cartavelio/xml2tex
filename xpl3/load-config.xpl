<?xml version="1.0" encoding="UTF-8"?>
<p:declare-step xmlns:p="http://www.w3.org/ns/xproc"
  xmlns:c="http://www.w3.org/ns/xproc-step"
  xmlns:xs="http://www.w3.org/2001/XMLSchema"
  xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
  xmlns:xml2tex="http://transpect.io/xml2tex"
  version="3.0"
  name="xml2tex-load-config"
  type="xml2tex:load-config">

  <p:documentation>
    Recursively loads and merges xml2tex configuration files via xml2tex:import,
    preserving base URIs, import precedence, charmap overrides, and optional
    collect-all-xsl template/function collection.
  </p:documentation>

  <p:input port="source" primary="true" sequence="true" content-types="xml">
    <p:empty/>
  </p:input>
  <p:output port="result" primary="true" content-types="xml"
    serialization="map { 'indent': true(), 'encoding': 'utf-8' }">
    <p:pipe step="resolve-imports" port="result"/>
  </p:output>
  <p:output port="report" primary="false" sequence="true" content-types="xml">
    <p:pipe step="resolve-imports" port="report"/>
  </p:output>

  <p:option name="href" as="xs:string" select="''"/>
  <p:option name="fail-on-error" as="xs:string" select="'no'"/>
  <p:option name="collect-all-xsl" as="xs:string" select="'no'">
    <p:documentation>
      If set to 'yes' or 'true', all xsl:templates with match attribute and
      all xsl:functions are collected across imported configs by signature.
    </p:documentation>
  </p:option>
  <p:option name="visited-uris" as="xs:string*" select="()"/>

  <p:count name="count">
    <p:with-input port="source">
      <p:pipe step="xml2tex-load-config" port="source"/>
    </p:with-input>
  </p:count>

  <p:choose name="initial-config">
    <p:with-input>
      <p:pipe step="count" port="result"/>
    </p:with-input>
    <p:when test="xs:integer(/c:result) eq 0">
      <p:output port="result" primary="true"/>
      <p:choose>
        <p:when test="normalize-space($href) eq ''">
          <p:output port="result" primary="true"/>
          <p:error code="xml2tex:missing-config">
            <p:with-input>
              <p:inline>
                <c:errors>
                  <c:error code="xml2tex:missing-config">xml2tex:load-config requires either a source document or a non-empty href option.</c:error>
                </c:errors>
              </p:inline>
            </p:with-input>
          </p:error>
        </p:when>
        <p:otherwise>
          <p:output port="result" primary="true"/>
          <p:try>
            <p:load name="loaded-root" href="{$href}"/>
            <p:add-attribute match="/*" attribute-name="xml:base"
              attribute-value="{(string(base-uri(/*))[normalize-space()], $href)[1]}"/>
            <p:catch name="catch-root">
              <p:error code="xml2tex:load-config-error">
                <p:with-input>
                  <p:pipe step="catch-root" port="error"/>
                </p:with-input>
              </p:error>
            </p:catch>
          </p:try>
        </p:otherwise>
      </p:choose>
    </p:when>
    <p:otherwise>
      <p:output port="result" primary="true"/>
      <p:identity>
        <p:with-input>
          <p:pipe step="xml2tex-load-config" port="source"/>
        </p:with-input>
      </p:identity>
    </p:otherwise>
  </p:choose>

  <p:variable name="root-base-uri" as="xs:string"
    select="replace((string(/*/@xml:base)[normalize-space()], string(base-uri(/*))[normalize-space()], string(base-uri(.))[normalize-space()], '')[1], '^file:/+', 'file:///')">
    <p:pipe step="initial-config" port="result"/>
  </p:variable>

  <p:variable name="next-visited" as="xs:string*"
    select="distinct-values((
      for $u in ($visited-uris, $root-base-uri[normalize-space()])
      return replace($u, '^file:/+', 'file:///')
    ))"/>

  <p:choose name="resolve-imports">
    <p:with-input>
      <p:pipe step="initial-config" port="result"/>
    </p:with-input>
    <p:when test="exists(//xml2tex:import)">
      <p:output port="result" primary="true">
        <p:pipe step="dedupe-named-templates" port="result"/>
      </p:output>
      <p:output port="report" primary="false" sequence="true">
        <p:pipe step="import-errors" port="result"/>
      </p:output>

      <p:viewport name="expand-imports" match="xml2tex:import">
        <p:variable name="import-href" as="xs:string" select="string(/xml2tex:import/@href)"/>
        <p:variable name="import-base" as="xs:string"
          select="(string(base-uri(/xml2tex:import))[normalize-space()], $root-base-uri)[1]"/>
        <p:variable name="resolved-uri" as="xs:string"
          select="replace(if (normalize-space($import-base) ne '') then string(resolve-uri($import-href, $import-base)) else $import-href, '^file:/+', 'file:///')"/>

        <p:choose>
          <p:when test="$resolved-uri = $next-visited">
            <p:output port="result" primary="true" sequence="true"/>
            <p:choose>
              <p:when test="$fail-on-error = ('yes', 'true')">
                <p:output port="result" primary="true" sequence="true"/>
                <p:error code="xml2tex:circular-import">
                  <p:with-input>
                    <p:inline>
                      <c:errors>
                        <c:error code="xml2tex:circular-import">Circular xml2tex configuration import detected: {$resolved-uri}</c:error>
                      </c:errors>
                    </p:inline>
                  </p:with-input>
                </p:error>
              </p:when>
              <p:otherwise>
                <p:output port="result" primary="true" sequence="true"/>
                <p:identity>
                  <p:with-input>
                    <p:inline>
                      <c:errors>
                        <c:error code="xml2tex:circular-import">Circular xml2tex configuration import skipped: {$resolved-uri}</c:error>
                      </c:errors>
                    </p:inline>
                  </p:with-input>
                </p:identity>
              </p:otherwise>
            </p:choose>
          </p:when>
          <p:otherwise>
            <p:output port="result" primary="true" sequence="true"/>
            <p:try name="try-load-import">
              <p:output port="result" primary="true"/>
              <p:load href="{$resolved-uri}"/>
              <p:add-attribute match="/*" attribute-name="xml:base"
                attribute-value="{(string(base-uri(/*))[normalize-space()], $resolved-uri)[1]}"/>
              <p:catch name="catch-import">
                <p:output port="result" primary="true"/>
                <p:choose>
                  <p:when test="$fail-on-error = ('yes', 'true')">
                    <p:output port="result" primary="true"/>
                    <p:error code="xml2tex:load-config-error">
                      <p:with-input>
                        <p:pipe step="catch-import" port="error"/>
                      </p:with-input>
                    </p:error>
                  </p:when>
                  <p:otherwise>
                    <p:output port="result" primary="true"/>
                    <p:identity>
                      <p:with-input>
                        <p:pipe step="catch-import" port="error"/>
                      </p:with-input>
                    </p:identity>
                  </p:otherwise>
                </p:choose>
              </p:catch>
            </p:try>

            <p:choose>
              <p:when test="exists(/c:errors)">
                <p:output port="result" primary="true" sequence="true"/>
                <p:identity/>
              </p:when>
              <p:otherwise>
                <p:output port="result" primary="true" sequence="true"/>
                <xml2tex:load-config name="recurse-import"
                  fail-on-error="{$fail-on-error}"
                  collect-all-xsl="{$collect-all-xsl}">
                  <p:with-input port="source">
                    <p:pipe step="try-load-import" port="result"/>
                  </p:with-input>
                  <p:with-option name="visited-uris" select="distinct-values(($next-visited, $resolved-uri))"/>
                </xml2tex:load-config>
                <p:identity>
                  <p:with-input>
                    <p:pipe step="recurse-import" port="result"/>
                    <p:pipe step="recurse-import" port="report"/>
                  </p:with-input>
                </p:identity>
              </p:otherwise>
            </p:choose>
          </p:otherwise>
        </p:choose>
      </p:viewport>

      <p:filter name="import-errors" select="/xml2tex:set/c:errors">
        <p:with-input port="source">
          <p:pipe step="expand-imports" port="result"/>
        </p:with-input>
      </p:filter>

      <p:xslt name="merge-imports">
        <p:with-input port="source">
          <p:pipe step="expand-imports" port="result"/>
        </p:with-input>
        <p:with-option name="parameters" select="map { QName('', 'collect-all-xsl'): $collect-all-xsl }"/>
        <p:with-input port="stylesheet">
          <p:inline expand-text="false">
            <xsl:stylesheet xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
              xmlns:xml2tex="http://transpect.io/xml2tex"
              xmlns="http://transpect.io/xml2tex"
              xmlns:xs="http://www.w3.org/2001/XMLSchema"
              version="2.0"
              exclude-result-prefixes="#all">

              <xsl:param name="collect-all-xsl" as="xs:string" select="'no'"/>

              <xsl:variable name="root" select="/xml2tex:set" as="element(xml2tex:set)"/>
              <xsl:variable name="imports" select="/xml2tex:set/xml2tex:set" as="element(xml2tex:set)*"/>

              <xsl:template match="@* | node()">
                <xsl:copy>
                  <xsl:apply-templates select="@*, node()"/>
                </xsl:copy>
              </xsl:template>

              <xsl:template match="/xml2tex:set">
                <xsl:copy>
                  <xsl:copy-of select="$imports/@* except $imports/@xml:base, @*"/>
                  <xsl:if test="not(@xml:base) and normalize-space(string(base-uri(.))) ne ''">
                    <xsl:attribute name="xml:base" select="base-uri(.)"/>
                  </xsl:if>

                  <xsl:sequence select="xml2tex:import-elements('xsl:param', 'name', $root, $imports, $collect-all-xsl),
                                        xml2tex:import-elements('xsl:key', 'name', $root, $imports, $collect-all-xsl),
                                        xml2tex:import-elements('xsl:variable', 'name', $root, $imports, $collect-all-xsl),
                                        xml2tex:import-elements('xsl:template', 'name', $root, $imports, $collect-all-xsl),
                                        xml2tex:import-elements('xsl:template', 'match', $root, $imports, $collect-all-xsl),
                                        xml2tex:import-elements('xsl:function', 'name', $root, $imports, $collect-all-xsl)"/>

                  <xsl:variable name="all-xsl-imports" as="element(xsl:import)*">
                    <xsl:for-each select="$imports/xsl:import, xsl:import">
                      <xsl:copy>
                        <xsl:attribute name="href" select="resolve-uri(@href, base-uri())"/>
                        <xsl:copy-of select="@* except @href, node()"/>
                      </xsl:copy>
                    </xsl:for-each>
                  </xsl:variable>
                  <xsl:for-each select="$all-xsl-imports">
                    <xsl:variable name="pos" select="position()"/>
                    <xsl:if test="not(@href = $all-xsl-imports[position() lt $pos]/@href)">
                      <xsl:copy-of select="."/>
                    </xsl:if>
                  </xsl:for-each>

                  <xsl:variable name="all-ns" select="($imports/xml2tex:ns, xml2tex:ns)" as="element(xml2tex:ns)*"/>
                  <xsl:for-each select="distinct-values($all-ns/@prefix)">
                    <xsl:variable name="pfx" select="." as="xs:string"/>
                    <xsl:apply-templates select="($all-ns[@prefix eq $pfx])[last()]"/>
                  </xsl:for-each>

                  <xsl:apply-templates select="xml2tex:style, $imports/xml2tex:style,
                                               (xml2tex:preamble, $imports/xml2tex:preamble)[1],
                                               (xml2tex:front, $imports/xml2tex:front)[1],
                                               (xml2tex:back, $imports/xml2tex:back)[1],
                                               $imports/xml2tex:template,
                                               $imports/xml2tex:regex,
                                               xml2tex:template,
                                               xml2tex:regex"/>
                  <xsl:if test="exists(xml2tex:charmap | $imports/xml2tex:charmap)">
                    <charmap>
                      <xsl:copy-of select="($imports/xml2tex:charmap/@ignore-imported-charmaps, xml2tex:charmap/@ignore-imported-charmaps)[1],
                                           xml2tex:charmap/xml2tex:char"/>
                      <xsl:if test="not(xml2tex:charmap[@ignore-imported-charmaps eq 'true'])">
                        <xsl:copy-of select="$imports/xml2tex:charmap/xml2tex:char[not(@character = /xml2tex:set/xml2tex:charmap/xml2tex:char/@character)]"/>
                      </xsl:if>
                    </charmap>
                  </xsl:if>
                </xsl:copy>
              </xsl:template>

              <xsl:template match="xml2tex:template | xml2tex:regex">
                <xsl:copy>
                  <xsl:attribute name="xml:base" select="base-uri()"/>
                  <xsl:apply-templates select="@* except @xml:base, node()"/>
                </xsl:copy>
              </xsl:template>

              <xsl:function name="xml2tex:hash-atts" as="xs:string">
                <xsl:param name="elt" as="element()"/>
                <xsl:sequence select="string-join(($elt/@match, $elt/@mode, $elt/@priority), '++')"/>
              </xsl:function>

              <xsl:function name="xml2tex:import-elements" as="element()*">
                <xsl:param name="element-name" as="xs:string"/>
                <xsl:param name="attribute-name" as="xs:string"/>
                <xsl:param name="root" as="element(xml2tex:set)"/>
                <xsl:param name="imports" as="element(xml2tex:set)*"/>
                <xsl:param name="collect-all-xsl" as="xs:string"/>
                <xsl:choose>
                  <xsl:when test="$collect-all-xsl = ('yes', 'true') and $element-name = 'xsl:template' and $attribute-name = 'match'">
                    <xsl:variable name="templates" select="$imports/xsl:template[@match], $root/xsl:template[@match]"/>
                    <xsl:for-each select="distinct-values(for $i in $templates return xml2tex:hash-atts($i))">
                      <xsl:variable name="hash" as="xs:string" select="."/>
                      <xsl:copy-of select="($templates[xml2tex:hash-atts(.) = $hash])[last()]"/>
                    </xsl:for-each>
                  </xsl:when>
                  <xsl:when test="$collect-all-xsl = ('yes', 'true') and $element-name = 'xsl:function'">
                    <xsl:variable name="functions" select="$imports/xsl:function, $root/xsl:function"/>
                    <xsl:for-each select="distinct-values(for $f in $functions return concat($f/@name, '~', count($f/xsl:param)))">
                      <xsl:variable name="name" as="xs:string" select="."/>
                      <xsl:copy-of select="($functions[@name = tokenize($name, '~')[1]]
                                                      [string(count(xsl:param)) = tokenize($name, '~')[2]])[last()]"/>
                    </xsl:for-each>
                  </xsl:when>
                  <xsl:otherwise>
                    <xsl:for-each select="distinct-values(($root/*[name() eq $element-name]/@*[name() eq $attribute-name],
                                                           $imports/*[name() eq $element-name]/@*[name() eq $attribute-name]))">
                      <xsl:variable name="name" select="." as="xs:string"/>
                      <xsl:copy-of select="($imports/*[name() eq $element-name][@*[name() eq $attribute-name] eq $name],
                                            $root/*[name() eq $element-name][@*[name() eq $attribute-name] eq $name])[last()]"/>
                    </xsl:for-each>
                  </xsl:otherwise>
                </xsl:choose>
              </xsl:function>
            </xsl:stylesheet>
          </p:inline>
        </p:with-input>
      </p:xslt>

      <!-- Remove global variables shadowed by parameters -->
      <p:delete match="/xml2tex:set/xsl:variable[for $name in @name
                                                 return preceding-sibling::xsl:param[@name eq $name]]"/>

      <!-- Prevent duplicate named templates -->
      <p:delete name="dedupe-named-templates"
        match="/xml2tex:set/xsl:template[@name]
                                        [for $name in @name
                                         return preceding-sibling::xsl:template[@name][@name eq $name]]"/>
    </p:when>
    <p:otherwise>
      <p:output port="result" primary="true"/>
      <p:output port="report" primary="false" sequence="true">
        <p:empty/>
      </p:output>
      <p:identity/>
    </p:otherwise>
  </p:choose>

</p:declare-step>
