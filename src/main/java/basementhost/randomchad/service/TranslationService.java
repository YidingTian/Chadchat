package basementhost.randomchad.service;

import basementhost.randomchad.model.TranslationResult;
public interface TranslationService {
	TranslationResult translate(String text, String targetLanguage);
}