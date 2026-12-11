package github.ag777.util.file.excel;

import org.apache.poi.EmptyFileException;
import org.apache.poi.openxml4j.exceptions.InvalidFormatException;
import org.apache.poi.openxml4j.exceptions.InvalidOperationException;
import org.apache.poi.openxml4j.exceptions.NotOfficeXmlFileException;
import org.apache.poi.openxml4j.opc.OPCPackage;
import org.apache.poi.openxml4j.opc.PackageAccess;
import org.apache.poi.openxml4j.opc.PackageRelationshipTypes;
import org.apache.poi.poifs.filesystem.FileMagic;
import org.apache.poi.xssf.usermodel.XSSFRelation;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.Set;

/** 根据 OOXML 容器的主文档关系识别工作簿，不加载工作表。 */
final class ExcelWorkbookFormat {

	private static final Set<String> XML_WORKBOOK_TYPES = Set.of(
			XSSFRelation.WORKBOOK.getContentType(),
			XSSFRelation.MACROS_WORKBOOK.getContentType(),
			XSSFRelation.TEMPLATE_WORKBOOK.getContentType(),
			XSSFRelation.MACRO_TEMPLATE_WORKBOOK.getContentType(),
			XSSFRelation.MACRO_ADDIN_WORKBOOK.getContentType());

	private ExcelWorkbookFormat() {
	}

	static boolean isOoxmlWorkbook(File file) throws IOException {
		try (InputStream input = new BufferedInputStream(Files.newInputStream(file.toPath()))) {
			if (FileMagic.valueOf(input) != FileMagic.OOXML) {
				return false;
			}
		} catch (EmptyFileException ignored) {
			return false;
		}

		OPCPackage workbookPackage;
		try {
			workbookPackage = OPCPackage.open(file, PackageAccess.READ);
		} catch (InvalidFormatException | NotOfficeXmlFileException ignored) {
			return false;
		} catch (InvalidOperationException e) {
			if (e.getCause() instanceof IOException ioException) {
				throw ioException;
			}
			throw e;
		}
		try {
			return hasWorkbookPart(workbookPackage, PackageRelationshipTypes.CORE_DOCUMENT)
					|| hasWorkbookPart(workbookPackage, PackageRelationshipTypes.STRICT_CORE_DOCUMENT);
		} finally {
			workbookPackage.revert();
		}
	}

	private static boolean hasWorkbookPart(OPCPackage workbookPackage, String relationType) {
		return workbookPackage.getPartsByRelationshipType(relationType).stream()
				.anyMatch(part -> XML_WORKBOOK_TYPES.contains(part.getContentType()));
	}
}
