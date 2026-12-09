/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.apex.internal;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;

import org.checkerframework.checker.nullness.qual.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.w3c.dom.Document;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;

import net.sourceforge.pmd.util.internal.xml.XmlUtil;

public final class ApexMetadata {
    private static final Logger LOG = LoggerFactory.getLogger(ApexMetadata.class);

    private ApexMetadata() { }

    public static @Nullable Double readApiVersion(Path sourceFile) {
        Path metaXmlPath = sourceFile.resolveSibling(sourceFile.getFileName() + "-meta.xml");
        if (!Files.isRegularFile(metaXmlPath)) {
            LOG.debug("File {} doesn't exist to read apiVersion", metaXmlPath);
            return null;
        }
        try (InputStream input = Files.newInputStream(metaXmlPath)) {
            DocumentBuilderFactory factory = XmlUtil.newDocumentBuilderFactory();
            factory.setNamespaceAware(false);
            Document document = factory.newDocumentBuilder().parse(input);
            NodeList nodes = document.getElementsByTagName("apiVersion");
            if (nodes.getLength() == 0) {
                LOG.debug("No apiVersion found in {}", metaXmlPath);
                return null;
            }
            return Double.parseDouble(nodes.item(0).getTextContent().trim());
        } catch (IOException | SAXException | ParserConfigurationException | NumberFormatException e) {
            LOG.debug("Could not read apiVersion from {}: {}", metaXmlPath, e.toString(), e);
            return null;
        }
    }
}
